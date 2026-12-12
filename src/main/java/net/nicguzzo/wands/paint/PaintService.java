package net.nicguzzo.wands.paint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.WandsMod.WandKeys;
import net.nicguzzo.wands.chalk.ChalkService;
import net.nicguzzo.wands.chalk.ChalkTargeting;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.compat.LinkedMaterialStorage;
import net.nicguzzo.wands.config.WandsConfig;
import net.nicguzzo.wands.items.PaintbrushItem;
import net.nicguzzo.wands.networking.Networking;
import net.nicguzzo.wands.utils.WandUtils;
import net.nicguzzo.wands.wand.InventoryManager;
import net.nicguzzo.wands.wand.PlayerWand;
import net.nicguzzo.wands.wand.Wand;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class PaintService {
    public static final String DRAFT_KEY = "PaintWallDraft";
    public static final String SYNC_KEY = "PaintSelection";
    public static final String MEMORY_SYNC_KEY = "PaintMemory";
    public static final String MEMORY_DIMENSION_KEY = "PaintMemoryDimension";
    public static final String MEMORY_VERSION_KEY = "PaintMemoryVersion";
    public static final String MEMORY_ANY_KEY = "PaintMemoryAny";
    public static final String MEMORY_DATA_KEY = "LastPaintArea";
    public static final String MEMORY_HISTORY_KEY = "PaintAreaHistory";
    private static final String CORNER = "PaintCorner";
    private static final String RECTANGLE = "paint_rectangle";
    private static final String MATCH_PALETTE = "PaintMatch";
    private static final String INTENSITY = "paint_intensity";

    private PaintService() {}

    public record Remembered(String dimension, PaintSelection selection) {}

    public static boolean isBrush(ItemStack stack) {
        return stack.getItem() instanceof PaintbrushItem;
    }

    public static boolean rectangle(ItemStack stack) {
        return isBrush(stack) && Compat.getBoolean(Compat.getTags(stack), RECTANGLE).orElse(false);
    }

    public static boolean matchPalette(ItemStack stack) {
        return isBrush(stack) && Compat.getBoolean(Compat.getTags(stack), MATCH_PALETTE).orElse(false);
    }

    public static int intensity(ItemStack stack) {
        if (!isBrush(stack)) return 30;
        int value = Compat.getInt(Compat.getTags(stack), INTENSITY).orElse(30);
        return Math.max(0, Math.min(100, value)) / 5 * 5;
    }

    public static int distribution(ItemStack stack) {
        return PaintMaterials.distribution(stack).ordinal();
    }

    public static boolean automatic(Player player, ItemStack brush) {
        return automatic(player, brush, null);
    }

    public static boolean automatic(Player player, ItemStack brush, PaintSelection selection) {
        return isBrush(brush) && PaintMaterials.chosenSource(player, brush,
                selection == null ? null : selection.anchorState()).isEmpty();
    }

    /** Ray hits on an attached overlay can recall its original backing face. */
    public static BlockPos growthBackingHit(Level level, BlockHitResult hit) {
        if (hit == null || hit.getDirection().getAxis() == Direction.Axis.Y) return null;
        BlockPos pos = hit.getBlockPos();
        if (!WandUtils.isChunkLoaded(level, pos)) return null;
        Direction attachment = hit.getDirection().getOpposite();
        return attachedGrowth(level.getBlockState(pos), attachment) ? pos.relative(attachment) : null;
    }

    private static boolean attachedGrowth(BlockState state, Direction attachment) {
        if (state.is(Blocks.GLOW_LICHEN)) return state.getValue(MultifaceBlock.getFaceProperty(attachment));
        return state.is(Blocks.VINE) && state.getValue(VineBlock.getPropertyForFace(attachment));
    }

    public static boolean canPlaceGrowth(Level level, PaintSelection selection, BlockPos target, BlockState state) {
        Direction attachment = selection.face().getOpposite();
        BlockPos backing = target.relative(attachment);
        return state != null && attachment.getAxis() != Direction.Axis.Y && attachedGrowth(state, attachment)
                && selection.stillEligible(level, backing) && level.getBlockState(target).isAir()
                && level.getWorldBorder().isWithinBounds(target) && supportsGrowth(level, target, state, attachment);
    }

    public static boolean supportsGrowth(Level level, BlockPos target, BlockState state, Direction attachment) {
        if (!PaintSelection.supportedTarget(level, target, state)) return false;
        BlockPos backing = target.relative(attachment);
        return MultifaceBlock.canAttachTo(level, attachment, backing, level.getBlockState(backing));
    }

    private static PaintRamp ramp(BlockState source, Direction face, PaintStyle style, ItemStack palette, boolean automatic) {
        if (automatic) return new PaintRamp(Pigments.ramp(source, face, style), face);
        if (!PigmentPalette.isPersonal(palette)) return null;
        return new PaintRamp(PigmentPalette.tones(palette), face);
    }

    public static BlockHitResult targetHit(Player player, int range) {
        return ChalkTargeting.clip(Compat.player_level(player), player, range,
                Compat.is_creative(player) ? ClipContext.Block.OUTLINE : ClipContext.Block.COLLIDER);
    }

    public static PaintSelection target(ServerPlayer player, PaintSelection corner) {
        return target(player, corner, targetHit(player, ChalkService.range()));
    }

    public static PaintSelection target(Player player, PaintSelection corner, BlockHitResult hit) {
        return target(player, corner, hit, false);
    }

    private static PaintSelection target(Player player, PaintSelection corner, BlockHitResult hit, boolean forceSurface) {
        ItemStack brush = player.getMainHandItem();
        if (!(brush.getItem() instanceof PaintbrushItem item)) return null;
        Level level = Compat.player_level(player);
        if (hit == null) return null;
        boolean creative = Compat.is_creative(player);
        int limit = selectionLimit(item, creative);
        if (limit <= 0) return null;
        if (corner != null && rectangle(brush)) {
            return PaintSelection.rectangle(level, corner, hit.getBlockPos(), hit.getDirection(), limit);
        }
        Set<Block> sources = new HashSet<>();
        BrushMix mix = matchPalette(brush) ? BrushMix.read(brush) : null;
        if (mix != null) {
            sources.addAll(mix.blocks());
        } else if (matchPalette(brush)) {
            BlockState anchor = level.getBlockState(hit.getBlockPos());
            ItemStack source = PaintMaterials.chosenSource(player, brush, anchor);
            var ramp = ramp(anchor, hit.getDirection(), PaintStyle.current(brush, source), source, source.isEmpty());
            if (ramp != null) {
                for (BlockState state : ramp.states()) sources.add(state.getBlock());
            } else {
                for (ItemStack entry : PaintMaterials.resolveSource(player, brush, source).entries()) {
                    if (entry.getItem() instanceof BlockItem itemBlock) sources.add(itemBlock.getBlock());
                }
            }
        }
        PaintSelection start = PaintSelection.corner(level, hit.getBlockPos(), hit.getDirection(), sources, creative);
        return start == null || !forceSurface && rectangle(brush) ? start
                : PaintSelection.surface(level, start, surfaceLimit(limit));
    }

    static int surfaceLimit(int limit) {
        return Math.min(limit, Math.max(1, WandsMod.config.paintbrush_surface_limit));
    }

    private static int selectionLimit(PaintbrushItem item, boolean creative) {
        return creative ? PaintSelection.UNLIMITED : Math.min(item.limit, WandsConfig.max_limit);
    }

    public static PaintMemory memory(Wand wand) {
        if (wand.paintMemory == null) {
            wand.paintMemory = PaintMemory.load(wand.player_data);
            if (wand.player_data != null && wand.player_data.contains(MEMORY_DATA_KEY)) {
                wand.paintMemory.save(wand.player_data);
            }
        }
        return wand.paintMemory;
    }

    private static PaintSelection findRemembered(ServerPlayer player, Wand wand, PaintbrushItem item, BlockHitResult hit) {
        if (hit == null) return null;
        Level level = Compat.player_level(player);
        String dimension = ChalkService.dimension(level);
        boolean creative = Compat.is_creative(player);
        BlockPos growthBacking = growthBackingHit(level, hit);
        return memory(wand).find(dimension, hit.getDirection(), hit.getBlockPos(), growthBacking,
                creative, selectionLimit(item, creative));
    }

    private static void remember(ServerPlayer player, Wand wand, PaintSelection selection) {
        String dimension = ChalkService.dimension(Compat.player_level(player));
        PaintMemory history = memory(wand);
        if (history.record(dimension, selection)) {
            wand.paintMemoryVersion++;
        }
        history.save(wand.player_data);
    }

    private static void selectFresh(ServerPlayer player, Wand wand, ItemStack brush, PaintbrushItem item, BlockHitResult hit) {
        selectFresh(player, wand, brush, item, hit, false);
    }

    private static void selectFresh(ServerPlayer player, Wand wand, ItemStack brush, PaintbrushItem item, BlockHitResult hit, boolean sample) {
        PaintMaterials.rememberOffhand(player, brush);
        PaintSelection selection = target(player, sample ? null : wand.paintCorner, hit, sample);
        if (selection != null && !selection.cells().isEmpty()) {
            wand.paintBrush = brush;
            wand.paintLevel = Compat.player_level(player);
            if (!sample && rectangle(brush) && wand.paintCorner == null) {
                wand.paintCorner = selection;
            } else {
                wand.paintCorner = null;
                wand.paintLock = selection;
                remember(player, wand, selection);
                syncMemory(player, wand, item, selection);
            }
        }
    }

    /** Recompute desired states from the frozen geometry and current material settings on both sides. */
    public static Map<BlockPos, BlockState> plan(Player player, PaintSelection selection) {
        return plan(player, selection, null);
    }

    /** A client can reuse geometry after validating its observed states with Analysis.matches. */
    public static Map<BlockPos, BlockState> plan(Player player, PaintSelection selection, ArchitecturalEffects.Analysis analysis) {
        return plan(player, selection, analysis, ItemStack.EMPTY);
    }

    /** A physical Palette editor may temporarily preview its own draft. */
    public static Map<BlockPos, BlockState> plan(Player player, PaintSelection selection, ArchitecturalEffects.Analysis analysis,
                                                  ItemStack draft) {
        return preview(player, selection, analysis, draft, player.getMainHandItem()).changes();
    }

    public record Preview(BrushMix mix, Map<BlockPos, BlockState> changes) {}

    public static Preview preview(Player player, PaintSelection selection, ArchitecturalEffects.Analysis analysis,
                                  ItemStack draft, ItemStack brush) {
        if (selection == null || !isBrush(brush) || WandsMod.config.disable_destroy_replace
                || selection.creative() && !Compat.is_creative(player)) return new Preview(null, Map.of());
        Level level = Compat.player_level(player);
        BrushMix mix = draft.isEmpty() ? BrushMix.read(brush) : null;
        if (mix == null) {
            ItemStack source = draft.isEmpty() ? PaintMaterials.chosenSource(player, brush, selection.anchorState()) : draft;
            PaintStyle style = PaintStyle.current(brush, source);
            if (!source.isEmpty() || style != PaintStyle.TEXTURE || PaintMaterials.hasTextureWindow(brush))
                return new Preview(null, planSource(player, selection, analysis, brush, source, style));
            mix = BrushSuggestions.clean(level, selection);
        }
        return new Preview(mix, planMix(player, selection, mix, PaintStyle.TEXTURE.amount(brush, selection), analysis));
    }

    private static Map<BlockPos, BlockState> planSource(Player player, PaintSelection selection,
            ArchitecturalEffects.Analysis analysis, ItemStack brush, ItemStack source, PaintStyle style) {
        Level level = Compat.player_level(player);
        boolean automatic = source.isEmpty();
        PaintRamp ramp = ramp(selection.anchorState(), selection.face(), style, source, automatic);
        if ((style == PaintStyle.SHADOW || style == PaintStyle.GRADIENT) && automatic) {
            ramp = ramp.forSurface(Pigments.appearance(selection.anchorState(), selection.face()), selection.cells().size());
        }
        if (style == PaintStyle.TEXTURE) return texture(player, brush, selection, level, ramp, automatic);
        if (style == PaintStyle.GROUND && style.simple(brush))
            return groundWeathering(player, brush, level, selection, ramp, analysis, source.isEmpty());
        if (style == PaintStyle.ORGANIC_BLEND) {
            var tones = ramp != null ? ramp.states() : PaintMaterials.resolve(player, brush).entries().stream()
                    .map(stack -> Block.byItem(stack.getItem()).defaultBlockState()).toList();
            if (tones.isEmpty()) return Map.of();
            int size = style.patchSize(brush), strength = style.blendStrength(brush);
            Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
            for (BlockPos pos : selection.cells()) {
                if (!selection.stillEligible(level, pos)) continue;
                BlockState tone = tones.get(OrganicBlend.tone(pos, tones.size(), size, strength));
                if (ramp == null) tone = tone.getBlock().withPropertiesOf(level.getBlockState(pos));
                addChange(level, selection, changes, pos, tone);
            }
            return changes;
        }
        if (style.architectural()) {
            boolean simple = style.simple(brush);
            int amount = style.amount(brush);
            double strength = simple ? .85 : style.strength(brush) / 100.0;
            if (selection.face().getAxis() == Direction.Axis.Y || strength == 0 || simple && amount == 0) return Map.of();
            if (analysis == null) analysis = ArchitecturalEffects.analyze(level, selection, style, style.reach(brush));
            Map<Block, TonalPalette> palettes = new HashMap<>();
            Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
            for (BlockPos pos : selection.cells()) {
                double influence = analysis.influence(pos);
                if (influence <= 0 || simple && !OrganicBlend.covers(pos, amount * (.65 + influence))
                        || !selection.stillEligible(level, pos)) continue;
                if (ramp != null) {
                    var surface = Pigments.appearance(level.getBlockState(pos), selection.face());
                    addChange(level, selection, changes, pos, ramp.shadow(pos, surface, influence * strength));
                } else {
                    TonalPalette palette = palettes.computeIfAbsent(selection.original(pos), base -> TonalPalette.from(player, brush, base));
                    addMaterial(level, selection, changes, pos, palette.sample(pos, style, influence, strength));
                }
            }
            return changes;
        }
        PaintMaterials.Selection materials = PaintMaterials.resolveSource(player, brush, source);
        int intensity = intensity(brush);
        if (intensity == 0 || ramp == null && materials.isEmpty()) return Map.of();
        if (selection.cells().isEmpty()) return Map.of();
        boolean physical = source.getItem() instanceof net.nicguzzo.wands.items.PaletteItem && !materials.isEmpty();
        boolean personalGradient = physical && materials.distribution() == PaintMaterials.Distribution.VERTICAL_GRADIENT;
        boolean sequential = physical && net.nicguzzo.wands.items.PaletteItem.getMode(source)
                == net.nicguzzo.wands.items.PaletteItem.PaletteMode.ROUND_ROBIN;
        Direction axis = PaintMaterials.gradientAxis(selection.face(), personalGradient
                && net.nicguzzo.wands.items.PaletteItem.horizontal(source));
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (BlockPos pos : selection.cells()) {
            int coordinate = PaintMaterials.coordinate(pos, axis);
            minY = Math.min(minY, coordinate);
            maxY = Math.max(maxY, coordinate);
        }
        if (!personalGradient && materials.distribution() == PaintMaterials.Distribution.VERTICAL_GRADIENT
                && selection.face().getAxis() == Direction.Axis.Y) return Map.of();
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        int sequenceIndex = 0;
        for (BlockPos pos : selection.cells()) {
            if (!PaintMaterials.affects(pos, intensity)
                    || !selection.stillEligible(level, pos)) continue;
            if (physical) {
                int index;
                if (personalGradient) index = materials.gradientAt(pos, axis, minY, maxY, net.nicguzzo.wands.items.PaletteItem.reversed(source));
                else if (sequential) index = sequenceIndex++ % materials.entries().size();
                else index = materials.patternIndex(pos);
                if (ramp != null) addChange(level, selection, changes, pos, ramp.swatchState(index));
                else addMaterial(level, selection, changes, pos, materials.entries().get(index));
            } else if (ramp != null) {
                var surface = Pigments.appearance(level.getBlockState(pos), selection.face());
                addChange(level, selection, changes, pos, ramp.ordinary(pos, surface, materials.distribution(), minY, maxY));
            } else {
                addMaterial(level, selection, changes, pos, materials.materialAt(pos, minY, maxY));
            }
        }
        return changes;
    }

    public static Map<BlockPos, BlockState> planMix(Player player, PaintSelection selection, BrushMix mix) {
        return planMix(player, selection, mix, PaintStyle.TEXTURE.amount(player.getMainHandItem(), selection));
    }

    public static Map<BlockPos, BlockState> planMix(Player player, PaintSelection selection, BrushMix mix, int intensity) {
        return planMix(player, selection, mix, intensity, null);
    }

    private static Map<BlockPos, BlockState> planMix(Player player, PaintSelection selection, BrushMix mix,
                                                     int intensity, ArchitecturalEffects.Analysis analysis) {
        if (selection == null || mix == null || !mix.valid() || !isBrush(player.getMainHandItem())
                || WandsMod.config.disable_destroy_replace || selection.creative() && !Compat.is_creative(player)) return Map.of();
        Level level = Compat.player_level(player);
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        if (mix.pattern() == BrushMix.Pattern.GROUND && analysis == null)
            analysis = ArchitecturalEffects.analyze(level, selection, PaintStyle.GROUND, PaintStyle.GROUND.reach(player.getMainHandItem()));
        mix.distribute(selection, intensity, analysis, (pos, block) -> {
            if (selection.stillEligible(level, pos))
                addChange(level, selection, changes, pos, block.withPropertiesOf(level.getBlockState(pos)));
        });
        return changes;
    }

    private static Map<BlockPos, BlockState> texture(Player player, ItemStack brush, PaintSelection selection,
                                                      Level level, PaintRamp ramp, boolean automatic) {
        int amount = PaintStyle.TEXTURE.amount(brush, selection);
        if (amount == 0) return Map.of();
        var tones = ramp == null ? List.<BlockState>of() : automatic
                ? ramp.textureTones(Pigments.appearance(selection.anchorState(), selection.face()), PaintMaterials.textureWindow(brush)) : ramp.states();
        var materials = ramp == null ? PaintMaterials.resolve(player, brush) : null;
        if (tones.isEmpty() && (materials == null || materials.isEmpty())) return Map.of();

        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        for (BlockPos pos : selection.cells()) {
            if (!OrganicBlend.covers(pos, amount) || !selection.stillEligible(level, pos)) continue;
            BlockPos swatch = pos.offset(113, -31, 67);
            if (materials != null) {
                addMaterial(level, selection, changes, pos, materials.materialAt(OrganicBlend.field(swatch, 6)));
            } else {
                int index = OrganicBlend.tone(swatch, tones.size(), 6, 35);
                addChange(level, selection, changes, pos, tones.get(index));
            }
        }
        return changes;
    }


    private record GroundCell(BlockPos pos, double influence, double priority) {}

    private static Map<BlockPos, BlockState> groundWeathering(Player player, ItemStack brush, Level level,
                                                              PaintSelection selection, PaintRamp ramp,
                                                              ArchitecturalEffects.Analysis analysis, boolean automatic) {
        int amount = PaintStyle.GROUND.amount(brush);
        Direction face = selection.face();
        if (amount == 0 || face.getAxis() == Direction.Axis.Y) return Map.of();
        if (analysis == null) analysis = ArchitecturalEffects.analyze(level, selection, PaintStyle.GROUND, PaintStyle.GROUND.reach(brush));
        var eligible = new ArrayList<GroundCell>();
        for (BlockPos pos : selection.cells()) {
            double influence = analysis.influence(pos);
            if (influence <= 0 || !selection.stillEligible(level, pos)) continue;
            eligible.add(new GroundCell(pos, influence, .60 * influence + .40 * OrganicBlend.field(pos, 5)));
        }
        eligible.sort(Comparator.comparingDouble(GroundCell::priority).reversed().thenComparingLong(cell -> cell.pos().asLong()));
        int pigmentBudget = (int) Math.round(eligible.size() * .58 * amount / 100);
        if (pigmentBudget == 0) return Map.of();
        Direction attachment = face.getOpposite();
        List<BlockState> green = List.of(), neutral = List.of();
        if (automatic) {
            if (ramp == null) ramp = new PaintRamp(Pigments.ramp(selection.anchorState(), face, PaintStyle.GROUND), face);
            var tones = ramp.states().stream().filter(state -> !state.is(selection.anchorState().getBlock())).toList();
            green = tones.stream().filter(PaintService::mossy).toList();
            neutral = tones.stream().filter(state -> !mossy(state)).toList();
        }
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        Map<Block, TonalPalette> palettes = new HashMap<>();
        int greenBudget = (pigmentBudget + 1) / 2;
        for (GroundCell cell : eligible) {
            if (changes.size() >= pigmentBudget) break;
            BlockPos pos = cell.pos();
            if (automatic) {
                boolean preferGreen = changes.size() < greenBudget;
                addGroundTone(level, selection, changes, pos, preferGreen ? green : neutral);
                if (!changes.containsKey(pos)) addGroundTone(level, selection, changes, pos, preferGreen ? neutral : green);
            } else if (ramp != null) {
                addChange(level, selection, changes, pos,
                        ramp.shadow(pos, Pigments.appearance(level.getBlockState(pos), face), cell.influence() * .85));
            } else {
                TonalPalette palette = palettes.computeIfAbsent(selection.original(pos), base -> TonalPalette.from(player, brush, base));
                addMaterial(level, selection, changes, pos, palette.sample(pos, PaintStyle.GROUND, cell.influence(), .85));
            }
        }
        if (eligible.size() < 4 || amount < 20 || changes.isEmpty()) return changes;
        int growthBudget = Math.min(changes.size(), Math.max(1, (int) Math.round(eligible.size() * .14 * amount / 100)));
        int vineBudget = growthBudget >= 2 && eligible.size() >= 12 ? Math.max(1, growthBudget / 5) : 0;
        BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(attachment), true);
        BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(attachment), true);
        eligible.sort(Comparator.comparingInt((GroundCell cell) -> PaintMaterials.materialValue(PaintMaterials.Distribution.RANDOM,
                Integer.MAX_VALUE, cell.pos().offset(137, 53, -89))).thenComparingLong(cell -> cell.pos().asLong()));
        int vines = addGroundGrowth(level, selection, changes, eligible, analysis, vine, vineBudget);
        addGroundGrowth(level, selection, changes, eligible, analysis, lichen, growthBudget - vines);
        return changes;
    }

    private static boolean mossy(BlockState state) {
        return state.is(Blocks.MOSSY_STONE_BRICKS) || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.MOSS_BLOCK);
    }

    private static void addGroundTone(Level level, PaintSelection selection, Map<BlockPos, BlockState> changes,
                                     BlockPos pos, List<BlockState> tones) {
        if (tones.isEmpty()) return;
        int index = OrganicBlend.tone(pos.offset(153, 17, 107), tones.size(), 4, 0);
        addChange(level, selection, changes, pos, tones.get(index));
    }

    private static int addGroundGrowth(Level level, PaintSelection selection, Map<BlockPos, BlockState> changes,
                                       List<GroundCell> eligible, ArchitecturalEffects.Analysis analysis,
                                       BlockState state, int budget) {
        if (budget == 0 || WandsConfig.denied.contains(state.getBlock())) return 0;
        int added = 0;
        for (GroundCell cell : eligible) {
            BlockPos pos = cell.pos();
            BlockPos exterior = pos.relative(selection.face());
            if (changes.containsKey(pos) || changes.containsKey(exterior)
                    || state.is(Blocks.VINE) && !analysis.deepGroundShade(pos)) continue;
            if (!canPlaceGrowth(level, selection, exterior, state)) continue;
            changes.put(exterior, state);
            if (++added == budget) break;
        }
        return added;
    }

    private static void addMaterial(Level level, PaintSelection selection, Map<BlockPos, BlockState> changes,
                                    BlockPos pos, ItemStack material) {
        if (material.getItem() instanceof BlockItem blockItem)
            addChange(level, selection, changes, pos, blockItem.getBlock().withPropertiesOf(level.getBlockState(pos)));
    }

    private static void addChange(Level level, PaintSelection selection, Map<BlockPos, BlockState> changes,
                                  BlockPos pos, BlockState desired) {
        BlockState current = level.getBlockState(pos);
        if (desired == null || current == desired
                || !PaintSelection.supportedTarget(level, pos, desired)) return;
        if (selection.creative() ? PaintSelection.creativeBlock(desired)
                : current.getLightEmission() == desired.getLightEmission() && PaintSelection.buildingBlock(level, pos, desired))
            changes.put(pos, desired);
    }

    public static Component shortage(Player player, Map<BlockPos, BlockState> changes) {
        if (changes.isEmpty() || Compat.is_creative(player)
                || LinkedMaterialStorage.maySupplyAdditionalMaterials(player, player.getMainHandItem())) return null;
        return InventoryManager.localShortage(player, changes.values());
    }

    public static void handle(ServerPlayer player, WandKeys key) {
        Wand wand = PlayerWand.get(player);
        if (wand == null) return;
        boolean confirmingDraft = key == WandKeys.PAINT_CONFIRM && wand.paintDraft != null;
        cancelIfChanged(player);
        ItemStack brush = player.getMainHandItem();
        if (!(brush.getItem() instanceof PaintbrushItem item) || !player.isAlive() || player.isSpectator()) return;
        switch (key) {
            case PAINT_ADD -> {
                PaintSelection lock = wand.paintLock;
                if (lock != null && wand.paintDraft == null && player.getAbilities().mayBuild && !WandsMod.config.disable_destroy_replace) {
                    int limit = surfaceLimit(selectionLimit(item, lock.creative()));
                    if (lock.cells().size() >= limit) return;
                    BlockHitResult hit = targetHit(player, ChalkService.range());
                    PaintSelection extra = target(player, null, hit, true);
                    PaintSelection combined = lock.append(extra, limit);
                    if (combined != lock) {
                        wand.paintLock = combined;
                        remember(player, wand, combined);
                        syncMemory(player, wand, item, combined);
                    }
                }
            }
            case PAINT_SAMPLE -> {
                if (wand.paintLock == null && player.getAbilities().mayBuild && !WandsMod.config.disable_destroy_replace)
                    selectFresh(player, wand, brush, item, targetHit(player, ChalkService.range()), true);
            }
            case PAINT_SELECT -> {
                if (wand.paintLock != null) return;
                selectFresh(player, wand, brush, item, targetHit(player, ChalkService.range()));
            }
            case PAINT_RECALL -> {
                if (wand.paintLock != null) return;
                BlockHitResult hit = targetHit(player, ChalkService.range());
                Level level = Compat.player_level(player);
                boolean creative = Compat.is_creative(player);
                int limit = selectionLimit(item, creative);
                String dimension = ChalkService.dimension(level);
                BlockPos growthBacking = growthBackingHit(level, hit);
                PaintMemory.RecallResult recalled = wand.paintCorner == null && hit != null
                        && player.getAbilities().mayBuild && !WandsMod.config.disable_destroy_replace
                        ? memory(wand).recall(dimension, hit.getDirection(), hit.getBlockPos(), growthBacking, creative, limit)
                        : null;
                if (recalled != null) {
                    if (recalled.promoted()) {
                        wand.paintMemoryVersion++;
                        memory(wand).save(wand.player_data);
                    }
                    PaintMaterials.rememberOffhand(player, brush);
                    wand.paintBrush = brush;
                    wand.paintLevel = level;
                    wand.paintLock = recalled.selection();
                    syncMemory(player, wand, item, recalled.selection());
                } else {
                    selectFresh(player, wand, brush, item, hit);
                }
            }
            case PAINT_REQUEST_MEMORY -> {
                BlockHitResult hit = targetHit(player, ChalkService.range());
                syncMemory(player, wand, item, findRemembered(player, wand, item, hit));
                return;
            }
            case PAINT_CONFIRM -> {
                if (confirmingDraft) {
                    sync(player, wand);
                    return;
                }
                PaintSelection lock = wand.paintLock;
                if (lock != null && player.getAbilities().mayBuild && !WandsMod.config.disable_destroy_replace) {
                    PaintMaterials.rememberOffhand(player, brush);
                    Map<BlockPos, BlockState> changes = plan(player, lock);
                    if (observesGeometry(player, lock) && !changes.equals(wand.paintExpected)) {
                        wand.paintExpected = changes;
                        sync(player, wand);
                        Compat.displayClientMessage(player, Compat.translatable("paint.wands.preview_changed"), true);
                        return;
                    }
                    Map<BlockPos, BlockState> applied = wand.doPaint(player, lock, changes);
                    if (!applied.isEmpty()) remember(player, wand, lock.afterPaint(applied));
                }
                clear(wand);
            }
            case PAINT_CANCEL -> clear(wand);
            case PAINT_MODE, PAINT_MATCH -> {
                clear(wand);
                CompoundTag tag = Compat.getTags(brush);
                if (key == WandKeys.PAINT_MODE) tag.putBoolean(RECTANGLE, !rectangle(brush));
                else tag.putBoolean(MATCH_PALETTE, !matchPalette(brush));
                Compat.saveCustomData(brush, tag);
            }
            case PAINT_INTENSITY_UP, PAINT_INTENSITY_DOWN, PAINT_STRENGTH_UP, PAINT_STRENGTH_DOWN -> {
                adjust(player, brush, key, wand.paintLock);
                rememberPreview(player, wand);
                player.inventoryMenu.broadcastChanges();
                return;
            }
            case PAINT_DISTRIBUTION, PAINT_DISTRIBUTION_PREVIOUS, PAINT_ADVANCED_NEXT, PAINT_ADVANCED_PREVIOUS -> {
                wand.paintDraft = null;
                int step = key == WandKeys.PAINT_DISTRIBUTION || key == WandKeys.PAINT_ADVANCED_NEXT ? 1 : -1;
                PaintSelection selected = wand.paintLock != null ? wand.paintLock :
                        wand.paintCorner != null ? wand.paintCorner : target(player, null);
                boolean vertical = selected == null || selected.face().getAxis() != Direction.Axis.Y;
                if (key == WandKeys.PAINT_ADVANCED_NEXT || key == WandKeys.PAINT_ADVANCED_PREVIOUS)
                    PaintStyle.cycle(brush, PaintMaterials.palette(player, brush, selected == null ? null : selected.anchorState()), step, vertical);
                else PaintStyle.cycleSimple(player, brush, step, vertical);
            }
            default -> { return; }
        }
        rememberPreview(player, wand);
        player.inventoryMenu.broadcastChanges();
        sync(player, wand);
    }

    /** Predict the same adjustment in the client HUD before the inventory acknowledgement arrives. */
    public static void adjust(Player player, ItemStack brush, WandKeys key) {
        adjust(player, brush, key, null);
    }

    public static void adjust(Player player, ItemStack brush, WandKeys key, PaintSelection selection) {
        int step = key == WandKeys.PAINT_INTENSITY_UP || key == WandKeys.PAINT_STRENGTH_UP ? 1 : -1;
        boolean strength = key == WandKeys.PAINT_STRENGTH_UP || key == WandKeys.PAINT_STRENGTH_DOWN;
        adjust(brush, selection, scrollStyle(player, brush, selection), step, strength);
    }

    public static PaintStyle scrollStyle(Player player, ItemStack brush, PaintSelection selection) {
        return BrushMix.read(brush) != null ? PaintStyle.TEXTURE :
                PaintStyle.current(brush, PaintMaterials.palette(player, brush, selection == null ? null : selection.anchorState()));
    }

    public static int scrollValue(ItemStack brush, PaintSelection selection, PaintStyle style) {
        if (style.simple(brush)) return style.amount(brush, selection);
        if (style == PaintStyle.ORGANIC_BLEND) return style.patchSize(brush);
        if (style.architectural()) return style.reach(brush);
        return intensity(brush);
    }

    public static void adjust(ItemStack brush, PaintSelection selection, PaintStyle style, int step, boolean strength) {
        if (style.simple(brush)) {
            if (!strength) style.adjustAmount(brush, step, selection);
        } else if (style.hasStrength()) style.adjust(brush, step, strength);
        else if (!strength) {
            CompoundTag tag = Compat.getTags(brush);
            tag.putInt(INTENSITY, Math.max(0, Math.min(100, intensity(brush) + 5 * step)));
            Compat.saveCustomData(brush, tag);
        }
    }

    public static void saveScroll(ServerPlayer player, int steps) {
        if (steps == 0 || steps < -20 || steps > 20) return;
        cancelIfChanged(player);
        Wand wand = PlayerWand.get(player);
        ItemStack brush = player.getMainHandItem();
        if (wand == null || wand.paintLock == null || wand.paintDraft != null || BrushMix.read(brush) != null) return;
        adjust(brush, wand.paintLock, scrollStyle(player, brush, wand.paintLock), steps, false);
        rememberPreview(player, wand);
        player.inventoryMenu.broadcastChanges();
    }

    public record WallDraft(ItemStack palette, ItemStack source) {}

    public static void saveMix(ServerPlayer player, BrushMix mix) {
        saveMix(player, mix, -1);
    }

    public static void saveMix(ServerPlayer player, BrushMix mix, int intensity) {
        ItemStack brush = player.getMainHandItem();
        if (!isBrush(brush) || !player.isAlive() || player.isSpectator()
                || intensity < -1 || intensity > 100 || mix != null && !mix.valid()) return;
        cancelIfChanged(player);
        BrushMix.store(brush, mix);
        if (mix != null && intensity >= 0) PaintStyle.TEXTURE.setAmount(brush, intensity);
        Wand wand = PlayerWand.get(player);
        if (wand != null) {
            wand.paintDraft = null;
            rememberPreview(player, wand);
            sync(player, wand);
        }
        player.inventoryMenu.broadcastChanges();
    }

    public static void setWallDraft(ServerPlayer player, WallDraft draft) {
        Wand wand = PlayerWand.get(player);
        if (wand != null && wand.paintLock != null && (draft != null || wand.paintDraft != null)) {
            wand.paintDraft = draft;
            sync(player, wand);
        }
    }

    private static boolean observesGeometry(ServerPlayer player, PaintSelection selection) {
        BrushMix mix = BrushMix.read(player.getMainHandItem());
        return mix != null ? mix.pattern() == BrushMix.Pattern.GROUND
                : PaintStyle.current(player, player.getMainHandItem()).usesGeometry(selection.face());
    }

    public static void rememberPreview(ServerPlayer player, Wand wand) {
        wand.paintExpected = wand.paintLock != null && observesGeometry(player, wand.paintLock)
                ? plan(player, wand.paintLock) : null;
    }

    public static void onHistoryReplay(ServerPlayer player, Wand wand, Map<BlockPos, BlockState> changed) {
        if (wand == null || changed == null || changed.isEmpty()) return;
        String dimension = ChalkService.dimension(Compat.player_level(player));
        PaintMemory history = memory(wand);
        if (history.reconcile(dimension, changed)) {
            history.save(wand.player_data);
        }
        if (wand.paintLock != null || wand.paintCorner != null || wand.paintDraft != null
                || wand.paintExpected != null || wand.paintBrush != null) {
            clear(wand);
            sync(player, wand);
        }
    }

    public static void cancelIfChanged(ServerPlayer player) {
        Wand wand = PlayerWand.get(player);
        if (wand != null && wand.paintBrush != null && (player.getMainHandItem() != wand.paintBrush
                || !player.isAlive() || player.isSpectator() || Compat.player_level(player) != wand.paintLevel
                || (wand.paintLock != null && wand.paintLock.creative() != Compat.is_creative(player))
                || (wand.paintCorner != null && wand.paintCorner.creative() != Compat.is_creative(player)))) {
            clear(wand);
            sync(player, wand);
        } else if (wand != null && wand.paintDraft != null && !Compat.is_same_with_components(wand.paintDraft.source(),
                PaintMaterials.chosenSource(player, wand.paintBrush, wand.paintLock.anchorState()))) {
            rememberPreview(player, wand);
            setWallDraft(player, null);
        }
    }

    private static void clear(Wand wand) {
        wand.paintDraft = null;
        wand.paintLock = null;
        wand.paintCorner = null;
        wand.paintExpected = null;
        wand.paintLevel = null;
        wand.paintBrush = null;
    }

    private static void sync(ServerPlayer player, Wand wand) {
        SelectionSync.send(wand.paintLock, wand.paintCorner, packet -> {
            if (wand.paintDraft != null && Compat.getBoolean(packet, SelectionSync.LAST).orElse(true))
                packet.put(DRAFT_KEY, Compat.ItemStack_save(wand.paintDraft.palette(), player.level()));
            Networking.SendPlayerData(player, packet);
        });
    }

    private static void syncMemory(ServerPlayer player, Wand wand, PaintbrushItem item, PaintSelection selection) {
        String dimension = ChalkService.dimension(Compat.player_level(player));
        boolean creative = Compat.is_creative(player);
        boolean hasAny = selection != null || memory(wand).hasAny(dimension, creative, selectionLimit(item, creative));
        int version = wand.paintMemoryVersion;
        SelectionSync.send(MEMORY_SYNC_KEY, selection == null ? null : selection.footprint(), null, packet -> {
            packet.putString(MEMORY_DIMENSION_KEY, dimension);
            packet.putInt(MEMORY_VERSION_KEY, version);
            packet.putBoolean(MEMORY_ANY_KEY, hasAny);
            Networking.SendPlayerData(player, packet);
        });
    }

    /** Split a large lock into ordered sub-packets and expose it only after it has arrived in full. */
    public static final class SelectionSync {
        private static final int CELLS_PER_PACKET = 8192;
        private static final String OFFSET = "PaintLockOffset";
        private static final String LAST = "PaintLockLast";
        private final String key;
        private Assembly incoming;

        public record Update(PaintSelection lock, PaintSelection corner) {}

        public SelectionSync() {
            this(SYNC_KEY);
        }

        public SelectionSync(String key) {
            this.key = key;
        }

        static void send(PaintSelection lock, PaintSelection corner, Consumer<CompoundTag> send) {
            send(SYNC_KEY, lock, corner, send);
        }

        private static void send(String key, PaintSelection lock, PaintSelection corner, Consumer<CompoundTag> send) {
            if (lock == null || lock.cells().size() <= CELLS_PER_PACKET) {
                CompoundTag packet = new CompoundTag();
                packet.put(key, lock == null ? new CompoundTag() : lock.encode());
                if (corner != null) packet.put(CORNER, corner.encode());
                send.accept(packet);
                return;
            }
            int count = lock.cells().size();
            for (int offset = 0; offset < count;) {
                int end = offset + Math.min(CELLS_PER_PACKET, count - offset);
                CompoundTag packet = new CompoundTag();
                packet.put(key, lock.slice(offset, end).encode());
                packet.putInt(OFFSET, offset);
                packet.putBoolean(LAST, end == count);
                if (end == count && corner != null) packet.put(CORNER, corner.encode());
                send.accept(packet);
                offset = end;
            }
        }

        public Update receive(CompoundTag packet) {
            PaintSelection part = packet.get(key) instanceof CompoundTag data ? PaintSelection.decode(data) : null;
            int offset = Compat.getInt(packet, OFFSET).orElse(-1);
            if (offset == -1) {
                reset();
                return new Update(part, readCorner(packet));
            }
            if (offset == 0) incoming = new Assembly();
            if (part == null || incoming == null || offset != incoming.cells.size()
                    || part.cells().isEmpty() || part.cells().size() > CELLS_PER_PACKET) {
                reset();
                return null;
            }
            incoming.cells.addAll(part.cells());
            incoming.variants.putAll(part.variants());
            incoming.states.putAll(part.states());
            incoming.faces.putAll(part.faces());
            if (!Compat.getBoolean(packet, LAST).orElse(false)) return null;
            PaintSelection lock = part.withCells(incoming.cells, incoming.variants, incoming.states, incoming.faces);
            reset();
            return new Update(lock, readCorner(packet));
        }

        public void reset() {
            incoming = null;
        }

        private static final class Assembly {
            final List<BlockPos> cells = new ArrayList<>();
            final Map<BlockPos, Block> variants = new HashMap<>();
            final Map<BlockPos, BlockState> states = new HashMap<>();
            final Map<BlockPos, Direction> faces = new HashMap<>();
        }
    }

    public static PaintSelection readSelection(CompoundTag packet) {
        return packet.get(SYNC_KEY) instanceof CompoundTag data ? PaintSelection.decode(data) : null;
    }

    public static PaintSelection readCorner(CompoundTag packet) {
        return packet.get(CORNER) instanceof CompoundTag data ? PaintSelection.decode(data) : null;
    }
}
