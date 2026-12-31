package dev.mayaqq.cynosure.core

import dev.mayaqq.cynosure.core.mod.Mod
import dev.mayaqq.cynosure.utils.asm.classFileFromName
import invoke.kitty.kritter.platform.Side
import net.fabricmc.api.EnvType
import net.fabricmc.loader.api.FabricLoader
import net.fabricmc.loader.impl.launch.FabricLauncher
import net.fabricmc.loader.impl.launch.FabricLauncherBase
import net.minecraft.client.Minecraft
import net.minecraft.server.MinecraftServer
import net.minecraft.server.TickTask
import net.minecraft.util.thread.BlockableEventLoop
import java.nio.file.Path
import kotlin.jvm.optionals.getOrNull


internal class PlatformHooksImpl : PlatformHooks {

    override val gameDir: Path
        get() = FabricLoader.getInstance().gameDir

    override val devEnvironment: Boolean
        get() = FabricLoader.getInstance().isDevelopmentEnvironment

    override val environment: Side
        get() = when (FabricLoader.getInstance().environmentType) {
            EnvType.CLIENT -> Side.CLIENT
            EnvType.SERVER -> Side.SERVER
        }

    override fun isModLoaded(modid: String): Boolean {
        return FabricLoader.getInstance().isModLoaded(modid)
    }

    override fun getMod(modid: String): Mod? {
        return FabricLoader.getInstance()
            .getModContainer(modid)
            .getOrNull()
            ?.let {
                Mod(
                    modid,
                    it.metadata.name,
                    it.metadata.description,
                    it.metadata.version.friendlyString,
                    it.metadata.getIconPath(64).getOrNull()
                )
            }
    }

    override fun currentLoader(): Loader = Loader.FABRIC
}

internal object GameInstanceImpl : GameInstance {
    override var currentServer: MinecraftServer? = null
        get() {
            if (field == null && FabricLoader.getInstance().environmentType == EnvType.CLIENT) {
                field = Minecraft.getInstance().singleplayerServer
            }
            return field
        }
        private set

    fun onLoadServer(server: MinecraftServer) {
        currentServer = server
    }

    fun onUnloadServer() {
        currentServer = null
    }

    override fun getEventLoop(side: Side): BlockableEventLoop<in TickTask> {
        return if (side == Side.CLIENT) Minecraft.getInstance()
        else currentServer ?: error("Cannot get server executor before server is loaded")
    }

    override fun getClassBytes(className: String): ByteArray =
        FabricLauncherBase.getLauncher()?.let { readClassBytes(it, className) }
            ?: error("Could not read class bytes for '$className'")
}

internal fun readClassBytes(launcher: FabricLauncher, className: String): ByteArray? {
    val normalizedName = className.trimStart('/').removeSuffix(".class")
    if (normalizedName.isBlank()) return null

    val binaryName = normalizedName.replace('/', '.')
    val launcherBytes = try {
        launcher.getClassByteArray(binaryName, false)
    } catch (_: Exception) {
        null
    }
    if (launcherBytes != null && launcherBytes.isNotEmpty()) {
        return launcherBytes
    }

    val resourcePath = classFileFromName(normalizedName)
    val resourceBytes = try {
        launcher.getResourceAsStream(resourcePath)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }
    if (resourceBytes != null && resourceBytes.isNotEmpty()) {
        return resourceBytes
    }

    val classLoaderBytes = try {
        launcher.targetClassLoader?.getResourceAsStream(resourcePath)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }
    if (classLoaderBytes != null && classLoaderBytes.isNotEmpty()) {
        return classLoaderBytes
    }

    return null
}