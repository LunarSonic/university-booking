package ru.universitybooking.dto;

import java.util.List;

public record ImportResult(
        int vertices,
        int edges,
        long elapsedMs,
        double verticesPerSecond,
        double edgesPerSecond,
        List<String> errors
) {}
