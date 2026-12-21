package com.payflow.merchant.web;

final class Paging {
    private Paging() {}
    static int page(Integer page) { return page == null || page < 0 ? 0 : Math.min(page, 100_000); }
    static int size(Integer size) { return size == null || size < 1 ? 20 : Math.min(size, 100); }
}
