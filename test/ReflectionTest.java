import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import sun.misc.Unsafe;

public class ReflectionTest {
    public static void main(String[] args) throws Exception {
        Field uf = Unsafe.class.getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        Unsafe unsafe = (Unsafe) uf.get(null);

        BlockPlaceEvent place = (BlockPlaceEvent) unsafe.allocateInstance(BlockPlaceEvent.class);
        Field f = BlockPlaceEvent.class.getDeclaredField("replacedBlockState");
        f.setAccessible(true);
        f.set(place, null);
        System.out.println("replacedBlockState set OK, value=" + f.get(place));

        BlockMultiPlaceEvent multi = (BlockMultiPlaceEvent) unsafe.allocateInstance(BlockMultiPlaceEvent.class);
        Field mf = BlockMultiPlaceEvent.class.getDeclaredField("states");
        mf.setAccessible(true);
        List<Object> list = new ArrayList<>();
        mf.set(multi, list);
        System.out.println("states (final) set OK, value=" + mf.get(multi));
    }
}
