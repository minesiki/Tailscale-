package com.tailtransfer.core;

import java.util.ArrayList;
import java.util.List;

public class ApiInfo {
    public String name = "";
    public String os = "";
    public String version = "";
    public int port;
    public String separator = System.getProperty("file.separator", "/");
    public List<Entry> roots = new ArrayList<>();
}
