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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ArtificialAnalysisTest {

    @Test
    void parsesEmbeddedScoresAndMatchesOpenCodeModelIds() {
        String model = "{\"id\":\"80ecf181-9035-4955-b4b1-5fe885ebeb1d\",\"slug\":\"deepseek-v4-1-flash\","
                + "\"name\":\"DeepSeek V4.1 Flash 1214 (Max)\",\"shortName\":\"DeepSeek V4.1 Flash 1214 (max)\","
                + "\"releaseDate\":\"2026-12-14\",\"intelligenceIndex\":39.565}";
        String html = "<script>self.__next_f.push([1," + Json.write(model) + "])</script>";

        Map<String, ArtificialAnalysis.Score> scores = ArtificialAnalysis.parse(html);
        assertEquals(39.565, scores.get("deepseek-v4-1-flash").intelligenceIndex(), 0.001);

        ModelOption base = new ModelOption("deepseek-v4.1-flash", "opencode-go", "DeepSeek V4.1 Flash 1214",
                List.of());
        ModelOption fast = new ModelOption("deepseek-v4.1-flash-fast", "opencode-go", "DeepSeek V4.1 Flash 1214 Fast",
                List.of());
        ModelOption free = new ModelOption("deepseek-v4.1-flash-free", "opencode", "DeepSeek V4.1 Flash 1214 Free",
                List.of());
        assertEquals("deepseek-v4-1-flash", ArtificialAnalysis.findScore(scores, base).slug());
        assertEquals("deepseek-v4-1-flash", ArtificialAnalysis.findScore(scores, fast).slug());
        assertEquals("deepseek-v4-1-flash", ArtificialAnalysis.findScore(scores, free).slug());
        assertNull(ArtificialAnalysis.findScore(scores,
                new ModelOption("unknown-model", "p", "Unknown", List.of())));
    }
}
