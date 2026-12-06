package com.yunduo.stretchbox.lsp

/**
* 模块是否已在 LSPosed 里激活：本应用在作用域里时，XposedEntry 会把 isActive 钩成返回 true。
* 没勾选本应用只会显示“未检测到”，不影响游戏里的功能。
*/
object LspStatus {
 @JvmStatic
 fun isActive(): Boolean = false
}
