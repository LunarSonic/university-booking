package ru.universitybooking.dto;

import java.util.List;

public record CyclePathDto(
        int length,
        List<Long> serviceIds
) {}
