package com.depopilot.server.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** REST sayfalama parametrelerini güvenli sınırlar içine alır. Sıralama her endpoint'te sabittir. */
public final class Paging {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private Paging() {
    }

    public static PageRequest of(int page, int size, Sort sort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, MAX_SIZE);
        return PageRequest.of(safePage, safeSize, sort);
    }
}
