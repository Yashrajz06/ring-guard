package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {
    public static <T> PageResponse<T> of(List<T> allItems, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, 200);
        long total = allItems.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / safeSize);
        int fromIndex = safePage * safeSize;
        if (fromIndex >= allItems.size()) {
            return new PageResponse<>(List.of(), safePage, safeSize, total, totalPages, false);
        }
        int toIndex = Math.min(fromIndex + safeSize, allItems.size());
        List<T> slice = List.copyOf(allItems.subList(fromIndex, toIndex));
        boolean hasNext = toIndex < allItems.size();
        return new PageResponse<>(slice, safePage, safeSize, total, totalPages, hasNext);
    }
}

