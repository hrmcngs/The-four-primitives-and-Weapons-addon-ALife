package com.example.mawalife.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** シェーダーパックの状態を、Oculus (Iris) の公開 API で調べる。Oculus が入っていなければ、いつも false */
final class ShaderPacks {

    private static final MethodHandle IN_USE = find("isShaderPackInUse"), SHADOWS = find("isRenderingShadowPass");

    private ShaderPacks() {}

    /** シェーダーパックで描いているか */
    static boolean inUse() {
        return ask(IN_USE);
    }

    /** シェーダーパックの影のために、太陽や月から見た景色を描いている最中か */
    static boolean drawingShadows() {
        return ask(SHADOWS);
    }

    private static MethodHandle find(String name) {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return lookup.findVirtual(api, name, MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable missing) {
            return null;
        }
    }

    private static boolean ask(MethodHandle question) {
        if (question == null) return false;
        try {
            return (boolean) question.invokeExact();
        } catch (Throwable broken) {
            return false;
        }
    }
}
