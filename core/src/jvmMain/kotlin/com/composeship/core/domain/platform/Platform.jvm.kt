package com.composeship.core.domain.platform

class JVMPlatform: Platform {
    override val name: String = "Java ${System.getProperty("java.version")}"
    override val type: PlatformType = PlatformType.DESKTOP
    override val isMac: Boolean = System.getProperty("os.name").contains("Mac", ignoreCase = true)
    override val version: String = System.getProperty("jpackage.app.version") ?: "1.1.5"
}

actual fun getPlatform(): Platform = JVMPlatform()
