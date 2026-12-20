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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = AdvancedMolecularAssemblers.MOD_ID)
public class FluidTest {
    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, AdvancedMolecularAssemblers.id("fluid_queue"), () -> FluidTest::fluidQueue);
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var id = AdvancedMolecularAssemblers.id("fluid_queue");
        var env = event.registerEnvironment(id);
        var data = new TestData<>(env, AdvancedMolecularAssemblers.id("empty"),
                160, 0, true, Rotation.NONE, false, 1, 1, false, 1);
        event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
    }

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
        var recipe = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var result = recipe.value().assemble(input);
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
