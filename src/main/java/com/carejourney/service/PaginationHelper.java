package com.carejourney.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

/**
 * Shared in-memory pagination slicer for filtered admin lists.
 */
public final class PaginationHelper {

    private PaginationHelper() {}

    public static <T> Page<T> toPage(List<T> items, int requestedPage, int requestedSize) {
        List<T> safeItems = items != null ? items : List.of();
        int size = Math.min(Math.max(requestedSize, 1), 50);
        int total = safeItems.size();
        int totalPages = total == 0 ? 1 : (int) Math.ceil((double) total / size);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        int fromIndex = Math.min(page * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        return new PageImpl<>(safeItems.subList(fromIndex, toIndex), PageRequest.of(page, size), total);
    }
}
