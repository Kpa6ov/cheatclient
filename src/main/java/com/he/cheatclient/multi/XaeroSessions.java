package com.he.cheatclient.multi;

import com.he.cheatclient.CheatClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.network.ClientPlayNetworkHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Xaero's Minimap keeps one module session and closes whichever session the
 * active player resolves to. A background account that never got a session
 * therefore breaks the active one when it becomes active.
 * This creates the missing session without finalizing any other account's.
 * shortcut: reflection into Xaero 26.x internals, revisit when the mod changes.
 */
public final class XaeroSessions {
    private static boolean resolved;
    private static Object modMain;
    private static Field currentSession;
    private static Field usable;
    private static Method createSession;
    private static Method init;
    private static Method getSession;
    private static Method setSession;
    private static Method cleanup;

    private XaeroSessions() {
    }

    /** Makes sure {@code handler} has a live Xaero session before it is rendered. */
    public static void ensure(ClientPlayNetworkHandler handler) {
        if (handler == null || !resolve()) {
            return;
        }
        try {
            Object session = getSession.invoke(handler);
            if (session != null && (boolean) usable.get(session)) {
                currentSession.set(null, session);
                return;
            }
            if (session != null) {
                cleanup.invoke(null, handler);
            }
            // Xaero closes the current module session while creating a new one; detach it first.
            currentSession.set(null, null);
            Object fresh = createSession.invoke(modMain);
            init.invoke(fresh, handler);
            setSession.invoke(handler, fresh);
            currentSession.set(null, fresh);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            CheatClient.LOGGER.warn("Xaero session handover failed", exception);
            resolved = false;
            clear();
        }
    }

    private static boolean resolve() {
        if (resolved) {
            return modMain != null;
        }
        resolved = true;
        if (!FabricLoader.getInstance().isModLoaded("xaerominimap")) {
            return false;
        }
        try {
            Class<?> core = Class.forName("xaero.common.core.XaeroMinimapCore");
            Class<?> sessionClass = Class.forName("xaero.common.XaeroMinimapSession");
            Class<?> handlerType = Class.forName("xaero.common.core.IXaeroMinimapClientPlayNetHandler");
            Field main = core.getDeclaredField("modMain");
            main.setAccessible(true);
            modMain = main.get(null);
            currentSession = core.getDeclaredField("currentSession");
            currentSession.setAccessible(true);
            usable = Class.forName("xaero.hud.HudSession").getDeclaredField("usable");
            usable.setAccessible(true);
            createSession = Class.forName("xaero.common.IXaeroMinimap").getMethod("createSession");
            init = sessionClass.getMethod("init", ClientPlayNetworkHandler.class);
            getSession = handlerType.getMethod("getXaero_minimapSession");
            setSession = handlerType.getMethod("setXaero_minimapSession", sessionClass);
            cleanup = core.getMethod("onPlayNetHandlerCleanup", ClientPlayNetworkHandler.class);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            CheatClient.LOGGER.warn("Xaero session API not found", exception);
            clear();
        }
        return modMain != null;
    }

    private static void clear() {
        modMain = null;
        currentSession = null;
        usable = null;
        createSession = null;
        init = null;
        getSession = null;
        setSession = null;
        cleanup = null;
    }
}
