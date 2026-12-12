/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media;

import java.util.List;

/**
 * A query against the photo library.
 */
public record PhotoFilter(Long folderId, boolean includeSubfolders, boolean favoritesOnly, boolean recentOnly,
        boolean videosOnly, String search, SortOrder sort, List<Long> tagIds, List<Long> photoIds) {

    /** How a result set is ordered. */
    public enum SortOrder {
        NAME("名前順"),
        DATE_NEWEST("新しい順"),
        DATE_OLDEST("古い順"),
        SIZE("サイズ順");

        private final String caption;

        SortOrder(String caption) {
            this.caption = caption;
        }

        public String label() {
            return caption;
        }
    }

    public PhotoFilter {
        search = search == null || search.isBlank() ? null : search.trim();
        tagIds = tagIds == null ? List.of() : List.copyOf(tagIds);
        photoIds = photoIds == null ? List.of() : List.copyOf(photoIds);
    }

    /** A filter showing every photo. */
    public static PhotoFilter all() {
        return new PhotoFilter(null, false, false, false, false, null, SortOrder.NAME, List.of(), List.of());
    }

    /** A filter showing every photo in the given folder. */
    public static PhotoFilter folder(long folderId) {
        return new PhotoFilter(folderId, false, false, false, false, null, SortOrder.NAME, List.of(), List.of());
    }

    /** A filter showing every photo in the given folder and its subfolders. */
    public static PhotoFilter folderTree(long folderId) {
        return new PhotoFilter(folderId, true, false, false, false, null, SortOrder.NAME, List.of(), List.of());
    }

    /** A filter showing favorites. */
    public static PhotoFilter favorites() {
        return new PhotoFilter(null, false, true, false, false, null, SortOrder.NAME, List.of(), List.of());
    }

    /** A filter showing recently imported photos. */
    public static PhotoFilter recent() {
        return new PhotoFilter(null, false, false, true, false, null, SortOrder.NAME, List.of(), List.of());
    }

    public PhotoFilter withSort(SortOrder sort) {
        return new PhotoFilter(folderId, includeSubfolders, favoritesOnly, recentOnly, videosOnly, search, sort, tagIds, photoIds);
    }

    public PhotoFilter withSearch(String search) {
        return new PhotoFilter(folderId, includeSubfolders, favoritesOnly, recentOnly, videosOnly, search, sort, tagIds, photoIds);
    }

    /**
     * Restricts the photos to folders carrying any of the given tags.
     *
     * @param tagIds the tag identifiers, or an empty list for no tag restriction
     * @return a filter with those tags
     */
    public PhotoFilter withTags(List<Long> tagIds) {
        return new PhotoFilter(folderId, includeSubfolders, favoritesOnly, recentOnly, videosOnly, search, sort, tagIds, photoIds);
    }

    /**
     * Restricts the result to the given photo identifiers, in the order of the query result.
     *
     * @param photoIds the identifiers, or an empty list for no restriction
     * @return a filter with those photos
     */
    public PhotoFilter withPhotoIds(List<Long> photoIds) {
        return new PhotoFilter(folderId, includeSubfolders, favoritesOnly, recentOnly, videosOnly, search, sort, tagIds, photoIds);
    }

    /**
     * Restricts the result to playable video files.
     *
     * @param enabled whether only videos should be shown
     * @return a filter with that restriction
     */
    public PhotoFilter withVideosOnly(boolean enabled) {
        return new PhotoFilter(folderId, includeSubfolders, favoritesOnly, recentOnly, enabled, search, sort, tagIds, photoIds);
    }

    /**
     * Tests whether this filter groups by capture date.
     *
     * @return true for the two date orders
     */
    public boolean groupsByDate() {
        return sort == SortOrder.DATE_NEWEST || sort == SortOrder.DATE_OLDEST;
    }
}
