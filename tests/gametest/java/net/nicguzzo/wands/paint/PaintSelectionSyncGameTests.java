package net.nicguzzo.wands.paint;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

public class PaintSelectionSyncGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void largeLockArrivesAtomicallyAndRetainsSources(GameTestHelper test) {
        var cells = new ArrayList<BlockPos>();
        for (int x = 0; x < 16385; x++) cells.add(new BlockPos(x, 60, 0));
        var anchor = cells.getFirst();
        var end = cells.getLast();
        var oak = Blocks.OAK_LOG;
        var spruce = Blocks.SPRUCE_LOG;
        var rotatedOak = oak.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        var rotatedSpruce = spruce.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        var lock = new PaintSelection(anchor, end, Direction.NORTH, oak, cells, false,
                Set.of(oak, spruce), Map.of(end, spruce), true, rotatedOak,
                Map.of(anchor, rotatedOak, end, rotatedSpruce));
        var packets = new ArrayList<CompoundTag>();
        PaintService.SelectionSync.send(lock, null, packets::add);
        test.assertTrue(packets.size() > 1, "A large selection should use multiple packets");

        var sync = new PaintService.SelectionSync();
        for (int i = 0; i < packets.size() - 1; i++) {
            test.assertTrue(sync.receive(packets.get(i)) == null, "The client must not lock a partial selection");
        }
        var update = sync.receive(packets.getLast());
        test.assertTrue(update != null && lock.equals(update.lock()), "All cells and source states must survive reassembly");

        test.assertTrue(sync.receive(packets.getFirst()) == null, "A new transfer must remain pending");
        var cleared = new ArrayList<CompoundTag>();
        PaintService.SelectionSync.send(null, null, cleared::add);
        test.assertTrue(sync.receive(cleared.getFirst()).lock() == null, "An ordinary clear should discard the partial lock");
        test.assertTrue(sync.receive(packets.getLast()) == null, "A discarded transfer cannot be resumed");
        test.succeed();
    }
}
