package dev.universaladmin.e2e.screenshots;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Arrays;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/**
 * Keeps the client away from whoever works on this computer. The flags it opens its window with get "hidden" added while
 * the class is loaded: nothing appears on the screen and nobody loses the focus. And there is no microphone for it - a mod
 * for talking would listen to the room -, neither through OpenAL nor through Java. All jars stay as they are.
 */
public final class HiddenWindow implements ClassFileTransformer {

    private static final String WINDOW = "com/mojang/blaze3d/platform/Window";
    /** {@code SDL_WINDOW_HIDDEN}. */
    private static final long HIDDEN = 0x8;
    private static final String OPENAL_MICROPHONES = "org/lwjgl/openal/ALC11";
    private static final String JAVA_SOUND_DEVICES = "com/sun/media/sound/DirectAudioDeviceProvider";

    private HiddenWindow() {
    }

    public static void premain(String arguments, Instrumentation instrumentation) {
        instrumentation.addTransformer(new HiddenWindow());
        // Asks what there is and opens nothing.
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            if (Arrays.stream(AudioSystem.getMixer(info).getTargetLineInfo()).anyMatch(line -> TargetDataLine.class.isAssignableFrom(line.getLineClass()))) {
                stop("there is still a microphone: " + info.getName());
            }
        }
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> before, ProtectionDomain domain, byte[] bytes) {
        try {
            return name == null ? null : switch (name) {
                case WINDOW -> hidden(bytes);
                // "No such device" and "no devices".
                case OPENAL_MICROPHONES -> returningZero(bytes, "alcCaptureOpenDevice");
                case JAVA_SOUND_DEVICES -> returningZero(bytes, "nGetNumDevices");
                default -> null;
            };
        } catch (RuntimeException | LinkageError e) {
            stop(name + " has changed: " + e);
            return null;
        }
    }

    private static byte[] hidden(byte[] bytes) {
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
    }

    /** Every method with {@code part} in its name does nothing but return 0. */
    private static byte[] returningZero(byte[] bytes, String part) {
        int[] changed = new int[1];
        ClassFile file = ClassFile.of();
        byte[] silent = file.transformClass(file.parse(bytes), (builder, element) -> {
            if (element instanceof MethodModel method && method.methodName().stringValue().contains(part)) {
                TypeKind kind = TypeKind.from(method.methodTypeSymbol().returnType());
                builder.withMethodBody(method.methodName(), method.methodType(), method.flags().flagsMask() & ~ClassFile.ACC_NATIVE, code -> {
                    if (kind == TypeKind.LONG) {
                        code.lconst_0();
                    } else {
                        code.iconst_0();
                    }
                    code.return_(kind);
                });
                changed[0]++;
            } else {
                builder.with(element);
            }
        });
        if (changed[0] == 0) {
            throw new IllegalStateException("no " + part);
        }
        return silent;
    }

    /** Better no picture than a window in the middle of somebody's work, or somebody listening. */
    private static void stop(String why) {
        System.err.println("The client is not started: " + why);
        Runtime.getRuntime().halt(3);
    }
}
