package com.tailtransfer.core;

import java.io.File;

/** 一个可被远端浏览的共享根目录。 */
public final class Root {
    private final String name;
    private final File file;

    public Root(String name, File file) {
        this.name = name;
        this.file = file;
    }

    public String getName() {
        return name;
    }

    public File getFile() {
        return file;
    }
}
