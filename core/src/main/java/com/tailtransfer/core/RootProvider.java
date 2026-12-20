package com.tailtransfer.core;

import java.util.List;

/** 返回当前允许共享的根目录，每次请求都会重新读取。 */
public interface RootProvider {
    List<Root> roots();
}
