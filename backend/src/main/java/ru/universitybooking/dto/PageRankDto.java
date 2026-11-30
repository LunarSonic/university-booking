package ru.universitybooking.dto;

public record PageRankDto(
        long sourceId,
        String name,
        double pageRank
) {}
