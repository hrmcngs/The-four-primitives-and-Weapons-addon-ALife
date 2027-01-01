import org.objectweb.asm.*;

import java.lang.instrument.*;
import java.security.ProtectionDomain;

/**
 * sh/play-with-bots.sh で起動したゲームにだけ付ける。
 *
 * 同じ Mac の中のサーバーには一瞬でつながるので、マイクラが接続の準備と最初の送信を別々のスレッドで
 * 同時に行い、まれに受信が止まったまま30秒後に切断される。最初の送信の前に少し待って避ける。
 */
public final class JoinAgent implements ClassFileTransformer {
    public static void premain(String options, Instrumentation instrumentation) {
        instrumentation.addTransformer(new JoinAgent());
    }

    @Override
    public byte[] transform(Module module, ClassLoader loader, String name, Class<?> old, ProtectionDomain domain, byte[] bytes) {
        if (!"net/minecraft/network/protocol/handshake/ClientIntentionPacket".equals(name)) return null;
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] errors) {
                MethodVisitor next = super.visitMethod(access, method, desc, signature, errors);
                if (!method.equals("<init>") || !desc.startsWith("(Ljava/lang/String;I")) return next;
                return new MethodVisitor(Opcodes.ASM9, next) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.RETURN) {
                            super.visitLdcInsn(300L);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Thread", "sleep", "(J)V", false);
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }
}
