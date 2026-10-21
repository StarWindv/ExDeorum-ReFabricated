/*
 * Ex Deorum
 * Copyright (c) 2024 thedarkcolour
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

/**
 * Modifications Copyleft (c) 2026 StarWindv
 * Ported to Fabric
 * SPDX-License-Identifier: GPL-3-Clause
 */

package top.starwindv.exdeorum.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import top.starwindv.exdeorum.blockentity.helper.EnergyHelper;
import top.starwindv.exdeorum.blockentity.helper.ItemHelper;
import top.starwindv.exdeorum.client.screen.RedstoneControlWidget;
import top.starwindv.exdeorum.compat.UpgradeInterop;
import top.starwindv.exdeorum.config.EConfig;
import top.starwindv.exdeorum.menu.MachineData;
import top.starwindv.exdeorum.transfer.RebornEnergyInterop;

import java.util.function.Function;

public abstract class AbstractMachineBlockEntity<M extends AbstractMachineBlockEntity<M>> extends EBlockEntity implements ExtendedMenuProvider<MachineData> {
    // Mirrors Tech Reborn's SPEED_CAP: the additive speed multiplier never reaches 1.0, so the
    // machine always takes at least one tick per operation.
    private static final double SPEED_CAP = 0.99d;

    public final ItemHelper inventory;
    public final EnergyHelper energy;
    // Tech Reborn upgrade column. Only populated when Reborn Core is present; empty otherwise.
    public final ItemHelper upgradeInventory;
    // Speed is additive and capped (like TR), power compounds per upgrade (like TR).
    private double speedMultiplier = 0.0d;
    private double powerMultiplier = 0.0d;
    protected int redstoneMode;
    // not saved to NBT
    protected boolean hasRedstonePower;
    // The TeamReborn energy adapter, created lazily by RebornEnergyInterop once some mod
    // provides the API. Kept as Object so this class never references the API directly.
    @Nullable
    private Object energyApi;

    @SuppressWarnings("unchecked")
    public AbstractMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Function<M, ItemHelper> inventory, int maxEnergy) {
        super(type, pos, state);

        this.inventory = inventory.apply((M) this);
        this.energy = new EnergyHelper(maxEnergy);
        this.upgradeInventory = new ItemHelper(UpgradeInterop.UPGRADE_SLOT_COUNT) {
            @Override
            public boolean isItemValid(int slot, net.minecraft.world.item.ItemStack stack) {
                return UpgradeInterop.isUpgrade(stack);
            }

            // One upgrade per slot. Vanilla's Slot.getMaxStackSize() reads the container's
            // getMaxStackSize(), so this is what actually caps GUI stacking to 1. (getSlotLimit
            // only feeds insertItem/automation, not the click path.)
            @Override
            public int getMaxStackSize() {
                return 1;
            }
        };
    }

    /**
     * Recomputes the speed and power multipliers from the upgrade inventory, and the extra energy
     * buffer from Energy Storage upgrades. Called at the start of every server tick, so inserting
     * or removing an upgrade takes effect immediately without an update packet.
     */
    protected void recomputeUpgrades() {
        this.speedMultiplier = 0.0d;
        this.powerMultiplier = 0.0d;
        int extraCapacity = 0;

        for (int i = 0; i < this.upgradeInventory.getSlots(); ++i) {
            var stack = this.upgradeInventory.getStackInSlot(i);

            if (UpgradeInterop.isOverclocker(stack)) {
                // Additive and capped, exactly like Tech Reborn's addSpeedMultiplier
                this.speedMultiplier = Math.min(this.speedMultiplier + EConfig.SERVER.upgradeOverclockerSpeed.get(), SPEED_CAP);
                // powerMultiplier is stored as a delta above the base 1.0, and getEffectiveEnergy
                // Consumption scales by (1 + delta). Tech Reborn multiplies the absolute value by
                // (1 + amount) per upgrade, so in delta form: (1 + delta) * (1 + amount) - 1.
                this.powerMultiplier = (1.0d + this.powerMultiplier) * (1.0d + EConfig.SERVER.upgradeOverclockerPower.get()) - 1.0d;
            } else if (UpgradeInterop.isEnergyStorage(stack)) {
                extraCapacity += EConfig.SERVER.upgradeEnergyStorageAmount.get();
            }
        }

        this.energy.setExtraCapacity(extraCapacity);
    }

    /**
     * The factor by which this machine processes faster thanks to Overclocker upgrades. 1.0 means
     * no upgrade; scales the per-tick progress of whatever the machine is doing.
     */
    public double getSpeedMultiplier() {
        return 1.0d / (1.0d - this.speedMultiplier);
    }

    /** The energy cost of the next tick, scaled by Overclocker upgrades. */
    public int getEffectiveEnergyConsumption() {
        return (int) Math.round(this.getEnergyConsumption() * (1.0d + this.powerMultiplier));
    }


    /**
     * This machine's energy as seen through the TeamReborn energy API. One adapter per
     * machine, so every cable transaction stages against the same transaction participant.
     */
    public Object getOrCreateEnergyApi() {
        if (this.energyApi == null) {
            this.energyApi = RebornEnergyInterop.createAdapter(this.energy);
        }

        return this.energyApi;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);

        this.inventory.serialize(output.child("inventory"));
        this.upgradeInventory.serialize(output.child("upgrades"));
        output.putInt("energy", this.energy.getEnergyStored());
        output.putInt("redstoneMode", this.redstoneMode);
    }

    @Override
    public void loadAdditional(ValueInput input) {
        super.loadAdditional(input);

        this.inventory.deserialize(input.childOrEmpty("inventory"));
        this.upgradeInventory.deserialize(input.childOrEmpty("upgrades"));
        this.energy.setStoredEnergy(input.getIntOr("energy", 0));
        this.redstoneMode = Mth.clamp(input.getIntOr("redstoneMode", 0), 0, 2);
    }

    @Override
    public void onLoad() {
        checkPoweredState(this.level, this.worldPosition);
    }

    public void checkPoweredState(Level level, BlockPos pos) {
        this.hasRedstonePower = level.hasNeighborSignal(pos);
    }

    public void setRedstoneMode(int redstoneMode) {
        this.redstoneMode = redstoneMode;
    }

    public int getRedstoneMode() {
        return this.redstoneMode;
    }

    @Override
    public InteractionResult useWithoutItem(Level level, Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(this);
            return InteractionResult.CONSUME;
        } else {
            return InteractionResult.SUCCESS;
        }
    }

    @Override
    public MachineData getScreenOpeningData(ServerPlayer player) {
        return new MachineData(getBlockPos(), (byte) this.redstoneMode);
    }

    public boolean stillValid(Player player) {
        if (this.level.getBlockEntity(this.worldPosition) != this) {
            return false;
        } else {
            return player.distanceToSqr(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5) <= 64.0;
        }
    }
    protected abstract boolean isRunning();

    protected abstract void tryStartRunning();

    // Only called serverside
    protected abstract void runMachineTick();

    protected abstract int getEnergyConsumption();

    protected void noEnergyTick() {}

    public ItemHelper getItemHandler() {
        return this.inventory;
    }

    public EnergyHelper getEnergyStorage() {
        return this.energy;
    }

    // Used by both sieve and hammer
    public static class ServerTicker<M extends AbstractMachineBlockEntity<M>> implements BlockEntityTicker<M> {
        @Override
        public void tick(Level level, BlockPos pos, BlockState state, M machine) {
            // Re-derive speed/power/capacity from the upgrade inventory before doing any work, so
            // slot changes apply on the very next tick with no update packet.
            machine.recomputeUpgrades();

            if (machine.redstoneMode == RedstoneControlWidget.REDSTONE_MODE_IGNORED || ((machine.redstoneMode == RedstoneControlWidget.REDSTONE_MODE_UNPOWERED)) != machine.hasRedstonePower) {
                var energyConsumption = machine.getEffectiveEnergyConsumption();

                if (machine.energy.getEnergyStored() >= energyConsumption) {
                    if (!machine.isRunning()) {
                        machine.tryStartRunning();
                    }
                    if (machine.isRunning()) {
                        machine.energy.extractEnergy(energyConsumption, false);
                        machine.runMachineTick();
                    }
                } else {
                    machine.noEnergyTick();
                }
            }
        }
    }
}
