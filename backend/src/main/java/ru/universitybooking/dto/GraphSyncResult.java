package ru.universitybooking.dto;

import java.util.List;

public record GraphSyncResult(
        int services,
        int users,
        int rooms,
        int bookings,
        int edges,
        List<String> errors
) {}
