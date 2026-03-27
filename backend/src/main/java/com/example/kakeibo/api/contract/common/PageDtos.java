package com.example.kakeibo.api.contract.common;

import java.util.List;

public class PageDtos {
    public record PageResponse<T>(List<T> items, int page, int size, long total) {}
}
