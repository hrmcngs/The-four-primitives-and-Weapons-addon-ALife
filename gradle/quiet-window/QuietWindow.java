import org.objectweb.asm.*;

import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;

/**
 * 開発用。起動した Minecraft のウィンドウが勝手に前へ出て、今見ている画面から移動させるのを防ぐ。
 * 引数が hidden なら、ウィンドウを見せもしない（自動テスト用）。配布する jar には入らない。
 */
public final class QuietWindow implements ClassFileTransformer {
    private static final int FOCUSED = 0x20001, VISIBLE = 0x20004, FOCUS_ON_SHOW = 0x2000C;

    private final int[] off;
    private final Set<String> ignored;

    private QuietWindow(boolean hidden) {
        off = hidden ? new int[] {FOCUSED, FOCUS_ON_SHOW, VISIBLE} : new int[] {FOCUSED, FOCUS_ON_SHOW};
        ignored = new HashSet<>(List.of("glfwFocusWindow", "glfwRequestWindowAttention"));
        if (hidden) ignored.addAll(List.of("glfwShowWindow", "glfwMaximizeWindow"));
    }

    public static void premain(String mode, Instrumentation instrumentation) {
        instrumentation.addTransformer(new QuietWindow("hidden".equals(mode)));
    }

    @Override
    public byte[] transform(Module module, ClassLoader loader, String name, Class<?> old, ProtectionDomain domain, byte[] bytes) {
        if (!"org/lwjgl/glfw/GLFW".equals(name)) return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] errors) {
                    MethodVisitor next = super.visitMethod(access, method, desc, signature, errors);
                    if (ignored.contains(method)) {
                        next.visitCode();
                        next.visitInsn(Opcodes.RETURN);
                        next.visitMaxs(0, 2);
                        next.visitEnd();
                        return null;
                    }
                    if (!method.equals("glfwCreateWindow")) return next;
                    return new MethodVisitor(Opcodes.ASM9, next) {
                        @Override
                        public void visitCode() {
                            super.visitCode();
                            for (int hint : off) {
                                super.visitLdcInsn(hint);
                                super.visitInsn(Opcodes.ICONST_0);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, name, "glfwWindowHint", "(II)V", false);
                            }
                        }
                    };
                }
            }, 0);
            return writer.toByteArray();
        } catch (Throwable failure) {
            // 失敗しても、いつもどおり前に出るだけで遊べる。
            failure.printStackTrace();
            return null;
        }
    }
}
