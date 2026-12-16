package com.evstation.generics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RecordManager<T> {
    private final List<T> records = new ArrayList<>();

    public void add(T record) {
        records.add(record);
    }

    public List<T> getRecords() {
        return Collections.unmodifiableList(records);
    }

    public int size() {
        return records.size();
    }
}
