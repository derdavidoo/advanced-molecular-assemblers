package dev.advancedmolecularassemblers.machine;

import java.util.Arrays;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.core.definitions.AEBlocks;
import appeng.crafting.pattern.AECraftingPattern;
import dev.advancedmolecularassemblers.AdvancedMolecularAssemblers;
import dev.advancedmolecularassemblers.content.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AdvancedMolecularAssemblers.MOD_ID)
@PrefixGameTestTemplate(false)
public class FluidTest {
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void fluidQueue(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.ASSEMBLER_2X.block().get());
        helper.setBlock(pos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos.east(), Blocks.BARREL);
        var host = (ParallelMolecularAssemblerBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var barrel = (Container) level.getBlockEntity(helper.absolutePos(pos.east()));

        // The bucket describes the crafting recipe. Provider inputs are supplied separately below.
        ItemStack[] grid = new ItemStack[9];
        Arrays.fill(grid, ItemStack.EMPTY);
        grid[0] = new ItemStack(Items.DIRT);
        grid[1] = new ItemStack(Items.WATER_BUCKET);
        var input = CraftingInput.of(3, 3, Arrays.asList(grid));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var result = recipe.value().assemble(input, level.registryAccess());
        if (!result.is(Items.MUD)) {
            throw new IllegalStateException("Expected the dirt and water test recipe");
        }

        // Fill both lanes and their queues, with item substitutions off and on.
        // Only jobs 1 and 4 use real buckets and should return an empty bucket.
        var water = new GenericStack(AEFluidKey.of(Fluids.WATER), 1000);
        for (int job = 0; job < 6; job++) {
            boolean fluid = job != 1 && job != 4;
            var encoded = PatternDetailsHelper.encodeCraftingPattern(recipe, grid, result, job >= 3, fluid);
            var plan = (AECraftingPattern) PatternDetailsHelper.decodePattern(encoded, level);
            if (fluid != water.equals(plan.getValidFluid(1))) {
                throw new IllegalStateException("Unexpected fluid substitution for job " + job);
            }
            var inputs = plan.getInputs();
            var counts = new KeyCounter[inputs.length];
            for (int i = 0; i < counts.length; i++) {
                counts[i] = new KeyCounter();
                var stack = inputs[i].getPossibleInputs()[0];
                counts[i].add(stack.what(), stack.amount() * inputs[i].getMultiplier());
            }
            long waterAmount = Arrays.stream(counts).mapToLong(c -> c.get(water.what())).sum();
            long bucketCount = Arrays.stream(counts).mapToLong(c -> c.get(AEItemKey.of(Items.WATER_BUCKET))).sum();
            if (waterAmount != (fluid ? 1000 : 0) || bucketCount != (fluid ? 0 : 1)) {
                throw new IllegalStateException("Unexpected provider inputs for job " + job);
            }
            if (!host.pushPattern(plan, counts, Direction.EAST)) {
                throw new IllegalStateException("Rejected job " + job);
            }
        }
        helper.runAfterDelay(100, () -> {
            int mud = barrel.countItem(Items.MUD);
            int buckets = barrel.countItem(Items.BUCKET);
            int total = 0;
            for (int i = 0; i < barrel.getContainerSize(); i++) {
                total += barrel.getItem(i).getCount();
            }
            if (mud != 6 || buckets != 2 || total != 8 || !host.getInternalInventory().isEmpty()
                    || host.getActiveLaneCount() != 0) {
                throw new IllegalStateException("Expected 6 mud and 2 buckets. Got mud=" + mud
                        + " buckets=" + buckets + " total=" + total + " awake=" + host.getActiveLaneCount());
            }
            helper.succeed();
        });
    }
}
