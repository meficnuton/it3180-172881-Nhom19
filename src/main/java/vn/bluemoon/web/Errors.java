package vn.bluemoon.web;

import java.util.LinkedHashMap;
import java.util.Map;

/** Tập lỗi kiểm tra dữ liệu theo từng trường, giữ nguyên lỗi đầu tiên của mỗi trường. */
public final class Errors {

    private final Map<String, String> messages = new LinkedHashMap<>();

    public void add(String field, String message) {
        messages.putIfAbsent(field, message);
    }

    public boolean has(String field) {
        return messages.containsKey(field);
    }

    public boolean any() {
        return !messages.isEmpty();
    }

    public boolean empty() {
        return messages.isEmpty();
    }

    public Map<String, String> asMap() {
        return messages;
    }

    public String first() {
        return messages.isEmpty() ? null : messages.values().iterator().next();
    }
}
