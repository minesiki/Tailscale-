package com.tailtransfer.core;

import java.util.ArrayList;
import java.util.List;

/** 应用持久化配置。 */
public class AppConfig {
    public String token = "";
    public List<Device> devices = new ArrayList<>();
    public String saveDir = "";
    /** 界面缩放比例：1.0 = 100%，最大 2.0 = 200%，步进 25%。 */
    public double uiScale = 1.0;
    /** 是否在文件列表中隐藏系统文件和隐藏文件。 */
    public boolean hideSpecialFiles = false;
    /** Windows：是否注册开机后在后台以托盘状态启动。缺省视为 true。 */
    public Boolean autoStartToTray;
}
