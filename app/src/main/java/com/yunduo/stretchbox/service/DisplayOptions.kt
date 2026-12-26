package com.yunduo.stretchbox.service

/** The public, own-content-only screen is the baseline. OEMs may reject special display groups. */
internal object DisplayOptions {
    private const val PUBLIC = 1
    private const val OWN_CONTENT_ONLY = 1 shl 3
    private const val TOUCH = 1 shl 6
    private const val ROTATE = 1 shl 7
    private const val DESTROY_CONTENT = 1 shl 8
    private const val TRUSTED = 1 shl 10
    private const val OWN_GROUP = 1 shl 11
    private const val OWN_FOCUS = 1 shl 14

    fun base(rotate: Boolean) = PUBLIC or OWN_CONTENT_ONLY or TOUCH or DESTROY_CONTENT or
        (if (rotate) ROTATE else 0)

    fun preferred(sdk: Int, rotate: Boolean): Int {
        val basic = base(rotate)
        if (sdk < 33) return basic
        return basic or TRUSTED or OWN_GROUP or (if (sdk >= 34) OWN_FOCUS else 0)
    }

    fun <T : Any> create(sdk: Int, rotate: Boolean, fallback: (String) -> Unit, make: (Int) -> T?): T {
        val flags = preferred(sdk, rotate)
        val reduced = base(rotate)
        if (flags != reduced) {
            val reason = try {
                make(flags)?.let { return it }
                "null"
            } catch (e: SecurityException) {
                e.javaClass.simpleName
            } catch (e: IllegalArgumentException) {
                e.javaClass.simpleName
            }
            fallback(reason)
        }
        return make(reduced) ?: error("DisplayManager 未创建虚拟屏")
    }
}
