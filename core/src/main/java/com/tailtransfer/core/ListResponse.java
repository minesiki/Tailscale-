package com.tailtransfer.core;

import java.util.ArrayList;
import java.util.List;

public class ListResponse {
    public String path = "";
    public String parent = "";
    public String separator = System.getProperty("file.separator", "/");
    public List<Entry> entries = new ArrayList<>();
}
