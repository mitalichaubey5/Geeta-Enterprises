package com.geeta.enterprises.dto;

import java.util.List;

public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long total,
        boolean hasMore
) {
    public static <T> PageResponse<T> of(List<T> items, int page, int size) {
        int from = Math.min(Math.max(page, 0) * Math.max(size, 1), items.size());
        int to = Math.min(from + Math.max(size, 1), items.size());
        List<T> slice = items.subList(from, to);
        return new PageResponse<>(List.copyOf(slice), Math.max(page, 0), Math.max(size, 1), items.size(), to < items.size());
    }
}
