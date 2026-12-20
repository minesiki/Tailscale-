package com.tailtransfer.core;

/** 文件或文件夹条目。 */
public class Entry {
    public String name = "";
    public String path = "";
    public boolean dir;
    public long size;
    public long modified;
    /** 文件是否带隐藏属性/以点开头。 */
    public boolean hidden;
    /** Windows 文件的 System 属性。 */
    public boolean system;

    public Entry() {
    }

    public Entry(String name, String path, boolean dir, long size, long modified) {
        this.name = name;
        this.path = path;
        this.dir = dir;
        this.size = size;
        this.modified = modified;
    }
}
