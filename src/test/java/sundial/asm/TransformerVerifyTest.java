package sundial.asm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Regression tests that run the transformed synthetic world classes through the real JVM
 * bytecode verifier.
 *
 * <p>
 * The earlier bytecode tests only matched instructions, so they missed an invalid stack:
 * on the server the increment window is preceded by two {@code WorldInfo} values on the
 * stack, not two {@code World}s. Replacing the window with a call that takes a
 * {@code World} left a {@code WorldInfo} where the verifier requires {@code ahb}, and
 * the JVM threw {@code VerifyError} when loading {@code WorldServer}. These tests define
 * tiny stub classes in a child-first class loader, define the transformed class there,
 * and invoke {@code b()} so both verification and execution are exercised.
 */
public class TransformerVerifyTest {

    private static final String WORLD = "ahb";
    private static final String WORLD_INFO = "ays";
    private static final String WORLD_HANDLER = "sundial/WorldHandler";
    private static final String RECORDER = "sundial/asm/TransformerVerifyTest$Recorder";
    private static final long TICK_RESULT = 1234L;

    /** Records what the stub WorldHandler received and returned. */
    public static final class Recorder {

        static Object world;
        static long time;
        static int tickCalls;

        static void reset() {
            world = null;
            time = 0L;
            tickCalls = 0;
        }

        public static void recordWorld(Object w) {
            world = w;
            tickCalls++;
        }

        public static void recordTime(long t) {
            time = t;
        }
    }

    /** Child-first loader for the generated stub and transformed classes. */
    private static final class StubLoader extends ClassLoader {

        private final Map<String, byte[]> definitions = new HashMap<String, byte[]>();

        StubLoader() {
            super(TransformerVerifyTest.class.getClassLoader());
        }

        void register(String name, byte[] bytes) {
            definitions.put(name, bytes);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && definitions.containsKey(name)) {
                    byte[] bytes = definitions.get(name);
                    loaded = defineClass(name, bytes, 0, bytes.length);
                }
                if (loaded != null) {
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        }
    }

    // ---- synthetic obfuscated classes (valid bytecode, unlike the text-match fixtures) ----

    private static byte[] worldStub() {
        ClassNode cn = base(WORLD, "java/lang/Object");
        addDefaultCtor(cn, "java/lang/Object");
        return write(cn);
    }

    private static byte[] worldInfoStub() {
        ClassNode cn = base(WORLD_INFO, "java/lang/Object");
        addDefaultCtor(cn, "java/lang/Object");
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "g", "()J", op(Opcodes.LCONST_0), op(Opcodes.LRETURN)));
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "n", "()J", op(Opcodes.LCONST_0), op(Opcodes.LRETURN)));
        cn.methods.add(
            method(
                Opcodes.ACC_PUBLIC,
                "c",
                "(J)V",
                new VarInsnNode(Opcodes.LLOAD, 1),
                call(Opcodes.INVOKESTATIC, RECORDER, "recordTime", "(J)V"),
                op(Opcodes.RETURN)));
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "o", "(J)V", op(Opcodes.RETURN)));
        return write(cn);
    }

    private static byte[] worldHandlerStub() {
        ClassNode cn = base(WORLD_HANDLER, "java/lang/Object");
        cn.methods.add(
            method(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "tick",
                "(L" + WORLD + ";)J",
                aload0(),
                call(Opcodes.INVOKESTATIC, RECORDER, "recordWorld", "(Ljava/lang/Object;)V"),
                new LdcInsnNode(Long.valueOf(TICK_RESULT)),
                op(Opcodes.LRETURN)));
        return write(cn);
    }

    private static byte[] worldClientClass() {
        ClassNode cn = base("bjf", WORLD);
        addDefaultCtor(cn, WORLD);
        cn.methods.add(
            method(
                Opcodes.ACC_PUBLIC,
                "b",
                "()V",
                // world-age clock: this.a(this.I() + 1) -> must stay untouched
                aload0(),
                aload0(),
                call(Opcodes.INVOKEVIRTUAL, "bjf", "I", "()J"),
                op(Opcodes.LCONST_1),
                op(Opcodes.LADD),
                call(Opcodes.INVOKEVIRTUAL, "bjf", "a", "(J)V"),
                // gamerule guard, popped so the stack stays balanced
                new LdcInsnNode("doDaylightCycle"),
                op(Opcodes.POP),
                // day/moon clock: this.b(this.J() + 1) -> replaced by WorldHandler.tick(this)
                aload0(),
                aload0(),
                call(Opcodes.INVOKEVIRTUAL, "bjf", "J", "()J"),
                op(Opcodes.LCONST_1),
                op(Opcodes.LADD),
                call(Opcodes.INVOKEVIRTUAL, "bjf", "b", "(J)V"),
                op(Opcodes.RETURN)));
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "I", "()J", op(Opcodes.LCONST_0), op(Opcodes.LRETURN)));
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "J", "()J", op(Opcodes.LCONST_0), op(Opcodes.LRETURN)));
        cn.methods.add(method(Opcodes.ACC_PUBLIC, "a", "(J)V", op(Opcodes.RETURN)));
        cn.methods.add(
            method(
                Opcodes.ACC_PUBLIC,
                "b",
                "(J)V",
                new VarInsnNode(Opcodes.LLOAD, 1),
                call(Opcodes.INVOKESTATIC, RECORDER, "recordTime", "(J)V"),
                op(Opcodes.RETURN)));
        return write(cn);
    }

    private static byte[] worldServerClass() {
        ClassNode cn = base("mt", WORLD);
        cn.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "x", "L" + WORLD_INFO + ";", null, null));

        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.instructions.add(aload0());
        ctor.instructions.add(call(Opcodes.INVOKESPECIAL, WORLD, "<init>", "()V"));
        ctor.instructions.add(aload0());
        ctor.instructions.add(new TypeInsnNode(Opcodes.NEW, WORLD_INFO));
        ctor.instructions.add(op(Opcodes.DUP));
        ctor.instructions.add(call(Opcodes.INVOKESPECIAL, WORLD_INFO, "<init>", "()V"));
        ctor.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, "mt", "x", "L" + WORLD_INFO + ";"));
        ctor.instructions.add(op(Opcodes.RETURN));
        cn.methods.add(ctor);

        cn.methods.add(
            method(
                Opcodes.ACC_PUBLIC,
                "b",
                "()V",
                // world-age clock on WorldInfo: n()J + 1 -> o(J)V, unconditional -> must stay
                aload0(),
                new FieldInsnNode(Opcodes.GETFIELD, "mt", "x", "L" + WORLD_INFO + ";"),
                aload0(),
                new FieldInsnNode(Opcodes.GETFIELD, "mt", "x", "L" + WORLD_INFO + ";"),
                call(Opcodes.INVOKEVIRTUAL, WORLD_INFO, "n", "()J"),
                op(Opcodes.LCONST_1),
                op(Opcodes.LADD),
                call(Opcodes.INVOKEVIRTUAL, WORLD_INFO, "o", "(J)V"),
                // gamerule guard, popped so the stack stays balanced
                new LdcInsnNode("doDaylightCycle"),
                op(Opcodes.POP),
                // day clock on WorldInfo: g()J + 1 -> c(J)V -> replaced by WorldHandler.tick(this)
                aload0(),
                new FieldInsnNode(Opcodes.GETFIELD, "mt", "x", "L" + WORLD_INFO + ";"),
                aload0(),
                new FieldInsnNode(Opcodes.GETFIELD, "mt", "x", "L" + WORLD_INFO + ";"),
                call(Opcodes.INVOKEVIRTUAL, WORLD_INFO, "g", "()J"),
                op(Opcodes.LCONST_1),
                op(Opcodes.LADD),
                call(Opcodes.INVOKEVIRTUAL, WORLD_INFO, "c", "(J)V"),
                op(Opcodes.RETURN)));
        return write(cn);
    }

    private static ClassNode base(String name, String superName) {
        ClassNode cn = new ClassNode();
        cn.version = Opcodes.V1_7;
        cn.access = Opcodes.ACC_PUBLIC;
        cn.name = name;
        cn.superName = superName;
        return cn;
    }

    private static void addDefaultCtor(ClassNode cn, String superName) {
        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.instructions.add(aload0());
        ctor.instructions.add(call(Opcodes.INVOKESPECIAL, superName, "<init>", "()V"));
        ctor.instructions.add(op(Opcodes.RETURN));
        cn.methods.add(ctor);
    }

    private static MethodNode method(int access, String name, String desc, AbstractInsnNode... insns) {
        MethodNode m = new MethodNode(access, name, desc, null, null);
        for (AbstractInsnNode n : insns) {
            m.instructions.add(n);
        }
        return m;
    }

    private static VarInsnNode aload0() {
        return new VarInsnNode(Opcodes.ALOAD, 0);
    }

    private static InsnNode op(int opcode) {
        return new InsnNode(opcode);
    }

    private static MethodInsnNode call(int opcode, String owner, String name, String desc) {
        return new MethodInsnNode(opcode, owner, name, desc, false);
    }

    private static byte[] write(ClassNode cn) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    private static StubLoader loaderWith(String name, byte[] transformed) {
        StubLoader loader = new StubLoader();
        loader.register(WORLD, worldStub());
        loader.register(WORLD_INFO, worldInfoStub());
        loader.register("sundial.WorldHandler", worldHandlerStub());
        loader.register(name, transformed);
        return loader;
    }

    private static Class<?> loadVerified(ClassLoader loader, String name) {
        try {
            return Class.forName(name, true, loader);
        } catch (VerifyError e) {
            throw new AssertionError("JVM verifier rejected transformed " + name + ": " + e.getMessage(), e);
        } catch (ClassFormatError e) {
            throw new AssertionError("JVM rejected malformed class " + name + ": " + e.getMessage(), e);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("could not load generated class " + name, e);
        }
    }

    // ---- tests ----

    @Test
    public void transformedWorldClientBytecodePassesJvmVerification() throws Exception {
        Recorder.reset();
        byte[] out = new Transformer()
            .transform("bjf", "net.minecraft.client.multiplayer.WorldClient", worldClientClass());
        Class<?> type = loadVerified(loaderWith("bjf", out), "bjf");
        Object instance = type.getDeclaredConstructor()
            .newInstance();
        type.getMethod("b")
            .invoke(instance);

        assertEquals("handler must run once", 1, Recorder.tickCalls);
        assertSame("handler must receive the world instance", instance, Recorder.world);
        assertEquals("tick result must reach the clock setter", TICK_RESULT, Recorder.time);
    }

    @Test
    public void transformedWorldServerBytecodePassesJvmVerification() throws Exception {
        Recorder.reset();
        byte[] out = new Transformer().transform("mt", "net.minecraft.world.WorldServer", worldServerClass());
        Class<?> type = loadVerified(loaderWith("mt", out), "mt");
        Object instance = type.getDeclaredConstructor()
            .newInstance();
        type.getMethod("b")
            .invoke(instance);

        assertEquals("handler must run once", 1, Recorder.tickCalls);
        assertSame("handler must receive the WorldServer instance", instance, Recorder.world);
        assertEquals("tick result must reach the clock setter", TICK_RESULT, Recorder.time);
    }
}
