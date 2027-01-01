/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** OpenCode Go and workspace budget usage reported by the OpenCode service. */
public record UsageLimits(Workspace workspace, GoUsage go, List<Budget> budgets) {

    /** The OpenCode Console workspace linked to this service. */
    public record Workspace(String id, String name, String usageURL) {
    }

    /** One OpenCode Go allowance window. */
    public record Meter(double percent, boolean limited, long resetsAt) {
    }

    /** Rolling, weekly and monthly OpenCode Go allowances. */
    public record GoUsage(Meter rolling, Meter weekly, Meter monthly) {
    }

    /** One Console spending budget. */
    public record Budget(String id, double limit, double spent, String scope, String per, String coverage,
            List<String> vendors, boolean picked, boolean shared, long resetsAt, List<BudgetModel> models) {
    }

    /** Spending attributed to one model inside a budget. */
    public record BudgetModel(String providerID, String modelID, String name, double spent) {
    }

    public UsageLimits {
        budgets = budgets == null ? List.of() : List.copyOf(budgets);
    }

    static UsageLimits parse(Object json) {
        if (!(json instanceof Map<?, ?>)) {
            return null;
        }
        Map<String, Object> map = Json.map(json);
        Workspace workspace = null;
        Object workspaceJson = map.get("workspace");
        if (workspaceJson instanceof Map<?, ?>) {
            Map<String, Object> w = Json.map(workspaceJson);
            workspace = new Workspace(Json.string(w, "id"), Json.string(w, "name"), Json.string(w, "usageURL"));
        }
        GoUsage go = null;
        if (map.get("go") instanceof Map<?, ?> goJson) {
            Map<String, Object> g = Json.map(goJson);
            go = new GoUsage(parseMeter(g.get("rolling")), parseMeter(g.get("weekly")), parseMeter(g.get("monthly")));
        }
        List<Budget> budgets = new ArrayList<>();
        for (Object item : Json.list(map.get("budgets"))) {
            Map<String, Object> b = Json.map(item);
            List<BudgetModel> models = new ArrayList<>();
            for (Object modelItem : Json.list(b.get("models"))) {
                Map<String, Object> m = Json.map(modelItem);
                models.add(new BudgetModel(Json.string(m, "providerID"), Json.string(m, "modelID"),
                        Json.string(m, "name"), number(m.get("spent"), 0)));
            }
            List<String> vendors = new ArrayList<>();
            for (Object vendor : Json.list(b.get("vendors"))) {
                if (vendor != null) {
                    vendors.add(String.valueOf(vendor));
                }
            }
            budgets.add(new Budget(Json.string(b, "id"), number(b.get("limit"), 0), number(b.get("spent"), 0),
                    Json.string(b, "scope"), Json.string(b, "per"), Json.string(b, "coverage"), List.copyOf(vendors),
                    Json.bool(b, "picked"), Json.bool(b, "shared"), Json.number(b, "resetsAt", 0),
                    List.copyOf(models)));
        }
        return new UsageLimits(workspace, go, budgets);
    }

    private static Meter parseMeter(Object json) {
        if (!(json instanceof Map<?, ?>)) {
            return null;
        }
        Map<String, Object> map = Json.map(json);
        return new Meter(number(map.get("percent"), 0), "rate-limited".equals(Json.string(map, "status"))
                || Json.bool(map, "limited"), Json.number(map, "resetsAt", 0));
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }
}
