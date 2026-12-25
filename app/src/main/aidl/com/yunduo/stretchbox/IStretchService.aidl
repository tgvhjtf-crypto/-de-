package com.yunduo.stretchbox;

import android.view.Surface;
import android.view.MotionEvent;

/** 运行在 Shizuku（shell 权限）进程中的服务接口 */
interface IStretchService {
    /** Shizuku 要求的销毁方法，事务号固定 */
    void destroy() = 16777114;

    /** 创建（或复用）虚拟屏，画面输出到 surface，返回 displayId；失败抛异常 */
    int createDisplay(int width, int height, int dpi, float refreshRate, in Surface surface) = 1;
    void resizeDisplay(int width, int height, int dpi) = 2;
    /** surface 可为 null（暂停输出） */
    void setSurface(in Surface surface) = 3;
    void releaseDisplay() = 4;

    /** 把应用启动到指定虚拟屏，返回 am 输出 */
    String launch(String pkg, int displayId, boolean forceStop) = 5;

    /** 本次游戏启动窗口内，尝试对支持倍速的短媒体会话请求 3×。 */
    int tryIntroSpeed(int displayId) = 17;

    /** 保留旧版服务的单向事务号。 */
    oneway void injectTouch(int displayId, in MotionEvent event) = 6;
    /** 仅在触摸发送线程调用。返回系统异步接收结果，不等待游戏处理或下一帧。 */
    boolean submitTouch(int displayId, in MotionEvent event) = 16;
    oneway void injectKey(int displayId, int keyCode) = 7;

    /** 创建虚拟屏之前调用：虚拟屏内容是否随旋转输出（陀螺仪修复模式用） */
    void configure(boolean rotatesWithContent) = 8;
    /** 锁定虚拟屏的旋转方向（0..3），返回命令输出 */
    String setDisplayRotation(int displayId, int rotation) = 9;

    /** 以 shell 权限读取系统文件（/proc、/sys），供性能监控使用 */
    String readFile(String path) = 10;

    /** Root 直改比例：wm size "宽x高"，并启动看守进程，游戏退出后自动恢复；返回命令输出 */
    String applyRatio(String size, String pkg) = 11;
    /** 恢复系统默认显示大小，返回命令输出 */
    String restoreRatio() = 12;

    /** 执行少量系统命令（只放行 settings / cmd display），返回输出 */
    String exec(String cmd) = 13;

/** 查询虚拟屏实际刷新率（Hz），读不到返回 0 */
    float displayRefreshRate(int displayId) = 15;

/** 以服务进程的权限（shell / root）运行模块脚本：path 必须在本应用的 modules 目录下，sha256 为脚本内容哈希（防篡改校验），返回合并后的输出 */
String runScript(String path, int timeoutSec, String sha256) = 14;
}
