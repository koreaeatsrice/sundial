package sundial.asm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Pins the structural clock matcher.
 *
 * <p>
 * The matcher finds long clock windows by SHAPE (long get, +1, long set). Both
 * vanilla 1.7.10 clocks — the day/moon clock ({@code worldTime}) and the
 * world-age clock ({@code totalWorldTime}) — are long windows of that shape;
 * only the one guarded by {@code "doDaylightCycle"} is the day/moon clock.
 */
public class ClockMatcherTest {

    private static final String OWNER = "bjf";

    private static InsnList longIncrement() {
        InsnList list = new InsnList();
        list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "J", "()J", false));
        list.add(new InsnNode(Opcodes.LCONST_1));
        list.add(new InsnNode(Opcodes.LADD));
        list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "b", "(J)V", false));
        return list;
    }

    private static InsnList intIncrement() {
        InsnList list = new InsnList();
        list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "I", "()I", false));
        list.add(new InsnNode(Opcodes.ICONST_1));
        list.add(new InsnNode(Opcodes.IADD));
        list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "a", "(I)V", false));
        return list;
    }

    @Test
    public void findsTheLongIncrementByShape() {
        InsnList insns = new InsnList();
        insns.add(new VarInsnNode(Opcodes.ALOAD, 0));
        insns.add(longIncrement());
        assertEquals(
            1,
            ClockMatcher.findLongIncrementWindows(insns)
                .size());
    }

    @Test
    public void ignoresIntCounters() {
        InsnList insns = new InsnList();
        insns.add(intIncrement());
        insns.add(longIncrement());
        List<AbstractInsnNode[]> windows = ClockMatcher.findLongIncrementWindows(insns);
        assertEquals("only long counters may match", 1, windows.size());
        assertEquals("()J", ((MethodInsnNode) windows.get(0)[0]).desc);
    }

    @Test
    public void daylightGuardSelectsTheDayClock() {
        InsnList insns = new InsnList();
        // world-age clock first: long shape, no gamerule string
        insns.add(longIncrement());
        // ... then the gated day/moon clock
        insns.add(new LdcInsnNode("doDaylightCycle"));
        insns.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "x", "()Lays;", false));
        insns.add(longIncrement());

        List<AbstractInsnNode[]> windows = ClockMatcher.findLongIncrementWindows(insns);
        assertEquals("both long clocks must match the shape", 2, windows.size());
        assertFalse(
            "the unguarded world-age window must not be selected",
            ClockMatcher.isDaylightGuarded(insns, windows.get(0)[0]));
        assertTrue(
            "the guarded day/moon window must be selected",
            ClockMatcher.isDaylightGuarded(insns, windows.get(1)[0]));
    }

    @Test
    public void unguardedLongClockIsRejected() {
        InsnList insns = new InsnList();
        insns.add(longIncrement());
        List<AbstractInsnNode[]> windows = ClockMatcher.findLongIncrementWindows(insns);
        assertEquals(1, windows.size());
        assertFalse(
            "a long clock without the guard must not be patched",
            ClockMatcher.isDaylightGuarded(insns, windows.get(0)[0]));
    }

    @Test
    public void mismatchedOwnersAreNotAClockWindow() {
        InsnList insns = new InsnList();
        insns.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "bjf", "J", "()J", false));
        insns.add(new InsnNode(Opcodes.LCONST_1));
        insns.add(new InsnNode(Opcodes.LADD));
        insns.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "ays", "b", "(J)V", false));
        assertEquals(
            0,
            ClockMatcher.findLongIncrementWindows(insns)
                .size());
    }
}
