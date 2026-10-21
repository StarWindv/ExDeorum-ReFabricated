/**
 * Copyleft (c) 2026 StarWindv
 * SPDX-License-Identifier: GPL-3.0
 */

package top.starwindv.exdeorum.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Soft hook into Tech Reborn's upgrade items, so the mechanical sieve and hammer can accept a
 * left-side upgrade column that looks and behaves like a Tech Reborn machine.
 *
 * <p>Nothing here needs Tech Reborn or Reborn Core at compile time, matching
 * {@code RebornEnergyInterop}: presence is probed with {@link FabricLoader}, and the two upgrades
 * we honour are recognised by their item ids. We deliberately do <em>not</em> reuse Tech Reborn's
 * {@code IUpgrade#process} — its first parameter is a {@code MachineBaseBlockEntity}, and our
 * machines are not one, so half the behaviours would NPE or silently no-op behind
 * {@code instanceof PowerAcceptorBlockEntity} checks. Instead we read their config semantics and
 * apply speed/power/capacity deltas on our own tick.
 *
 * <p>Only the overclocker (faster, thirstier) and energy storage (bigger buffer) upgrades are
 * accepted. Transformer, superconductor and muffler are rejected outright: transformer raises a
 * voltage tier our flat energy buffer does not have, superconductor only targets the AESU, and
 * muffler silences a work loop these machines do not play.
 */
public final class UpgradeInterop {
    public static final int UPGRADE_SLOT_COUNT = 4;

    // Tech Reborn's own GUI art and translation, reused so the column matches their machines.
    public static final Identifier UPGRADES_SPRITE = Identifier.fromNamespaceAndPath(ModIds.REBORNCORE, "upgrades");
    public static final String UPGRADES_TOOLTIP_KEY = "reborncore.gui.tooltip.upgrades";

    public static final Identifier OVERCLOCKER_ID = Identifier.fromNamespaceAndPath(ModIds.TECHREBORN, "overclocker_upgrade");
    public static final Identifier ENERGY_STORAGE_ID = Identifier.fromNamespaceAndPath(ModIds.TECHREBORN, "energy_storage_upgrade");

    private static final boolean LOADED = FabricLoader.getInstance().isModLoaded(ModIds.REBORNCORE);

    private UpgradeInterop() {
    }

    /** Whether Reborn Core is present, i.e. whether machines get an upgrade column at all. */
    public static boolean isLoaded() {
        return LOADED;
    }

    /** Whether this stack is one of the two upgrades these machines actually honour. */
    public static boolean isUpgrade(@Nullable ItemStack stack) {
        if (!LOADED || stack == null || stack.isEmpty()) {
            return false;
        }
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return OVERCLOCKER_ID.equals(id) || ENERGY_STORAGE_ID.equals(id);
    }

    public static boolean isOverclocker(@Nullable ItemStack stack) {
        return LOADED && stack != null && OVERCLOCKER_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static boolean isEnergyStorage(@Nullable ItemStack stack) {
        return LOADED && stack != null && ENERGY_STORAGE_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
