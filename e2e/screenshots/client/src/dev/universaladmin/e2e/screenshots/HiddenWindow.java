package dev.universaladmin.e2e.screenshots;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * Adds "hidden" to the flags the client opens its window with, while the class is loaded: nothing appears on the
 * screen and nobody loses the focus. The client's jar stays as it is.
 */
public final class HiddenWindow implements ClassFileTransformer {

    private static final String WINDOW = "com/mojang/blaze3d/platform/Window";
    /** {@code SDL_WINDOW_HIDDEN}. */
    private static final long HIDDEN = 0x8;

    private HiddenWindow() {
    }

    public static void premain(String arguments, Instrumentation instrumentation) {
        instrumentation.addTransformer(new HiddenWindow());
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> before, ProtectionDomain domain, byte[] bytes) {
        if (!WINDOW.equals(name)) {
            return null;
        }
        try {
            int[] changed = new int[1];
            CodeTransform hide = (builder, element) -> {
                if (element instanceof ConstantInstruction constant && constant.constantValue() instanceof Long flags) {
                    builder.loadConstant(flags | HIDDEN);
                    changed[0]++;
                } else {
                    builder.with(element);
                }
            };
            ClassFile file = ClassFile.of();
            byte[] hidden = file.transformClass(file.parse(bytes), ClassTransform.transformingMethodBodies(
                    method -> method.methodName().equalsString("createWindow"), hide));
            if (changed[0] == 0) {
                throw new IllegalStateException("createWindow has no flags any more");
            }
            return hidden;
        } catch (RuntimeException | LinkageError e) {
            // Better no picture than a window in the middle of somebody's work.
            System.err.println("The window cannot be hidden in this version of the client: " + e);
            Runtime.getRuntime().halt(3);
            return null;
        }
    }
}
