package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.ObjectMapper;

final class JsonUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonUtil() {
    }

    static ObjectMapper mapper() {
        return MAPPER;
    }
}
