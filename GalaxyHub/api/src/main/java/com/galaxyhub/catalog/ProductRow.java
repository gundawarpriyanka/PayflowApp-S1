package com.galaxyhub.catalog;

import java.util.List;

public record ProductRow(long id, String slug, String name, String series, String tagline, String description,
                         List<String> highlights, int sortOrder, boolean active) {}
