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

package top.starwindv.exdeorum.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import top.starwindv.exdeorum.blockentity.AbstractMachineBlockEntity;
import top.starwindv.exdeorum.compat.UpgradeInterop;
import top.starwindv.exdeorum.network.NetworkHandler;

public abstract class AbstractMachineMenu<M extends AbstractMachineBlockEntity<M>> extends AbstractContainerMenu {
    protected static final int PLAYER_SLOTS = 36; // hotbar + inventory

    @Nullable
    private final ServerPlayer player;
    public final M machine;

    public int prevEnergy;
    // The machine's max buffer, which Energy Storage upgrades raise above the base config value.
    // Synced so the client energy bar renders against the real capacity, not the config default.
    public int prevMaxEnergy;

    protected AbstractMachineMenu(MenuType<?> pMenuType, int pContainerId, Inventory playerInventory, M machine) {
        super(pMenuType, pContainerId);

        this.machine = machine;
        // prevEnergy and prevMaxEnergy are deliberately left at 0 here. The server must see them as
        // "not yet sent" so syncProperties() diffs against the real values and pushes them on open.
        // Initializing prevMaxEnergy to the server's (already upgrade-inflated) max would make that
        // diff always false, so property 1 would never be sent, and the client would render the bar
        // against its own base capacity while prevEnergy reflects the upgraded charge — overflowing
        // the fill above the bar. The client also cannot derive the upgraded max itself, since
        // recomputeUpgrades() only runs in the server ticker.
        if (playerInventory.player instanceof ServerPlayer serverPlayer) {
            this.player = serverPlayer;
        } else {
            this.player = null;
        }
    }

    // todo find a better way to do this
    @SuppressWarnings({"DataFlowIssue", "unchecked"})
    protected static <M extends AbstractMachineBlockEntity<M>> M readPayload(Inventory playerInventory, MachineData data) {
        var machine = (M) playerInventory.player.level().getBlockEntity(data.pos());
        machine.setRedstoneMode(data.redstoneMode());
        return machine;
    }

    // Call after own slots have been added
    protected final void addPlayerSlots(Inventory playerInventory, int startY) {
        // Inventory
        for (int i = 0; i < 3; ++i) {
            for (int j = 0; j < 9; ++j) {
                addSlot(new Slot(playerInventory, j + i * 9 + 9, 8 + j * 18, startY + i * 18));
            }
        }
        // Hotbar
        for (int k = 0; k < 9; ++k) {
            addSlot(new Slot(playerInventory, k, 8 + k * 18, startY + 58));
        }
    }

    /**
     * Adds the Tech Reborn upgrade column to the left of the machine GUI, at the same coordinates
     * their own machines use (x = -18, first slot y = 12). No-op unless Reborn Core is present.
     */
    protected final void addUpgradeSlots(M machine) {
        if (!UpgradeInterop.isLoaded()) {
            return;
        }
        for (int i = 0; i < UpgradeInterop.UPGRADE_SLOT_COUNT; ++i) {
            addSlot(machine.upgradeInventory.createSlot(i, -18, 12 + i * 18));
        }
    }

    // When the server sends a menu property message, the client handles the synced property here.
    public void setClientProperty(int index, int value) {
        if (index == 0) {
            this.prevEnergy = value;
        } else if (index == 1) {
            this.prevMaxEnergy = value;
        }
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();

        if (this.player != null) {
            syncProperties(this.player);
        }
    }

    @Override
    public void broadcastFullState() {
        super.broadcastFullState();

        if (this.player != null) {
            syncProperties(this.player);
        }
    }

    protected void syncProperties(ServerPlayer player) {
        if (this.prevEnergy != this.machine.energy.getEnergyStored()) {
            this.prevEnergy = this.machine.energy.getEnergyStored();

            NetworkHandler.sendMenuProperty(player, this.containerId, 0, this.prevEnergy);
        }
        if (this.prevMaxEnergy != this.machine.energy.getMaxEnergyStored()) {
            this.prevMaxEnergy = this.machine.energy.getMaxEnergyStored();

            NetworkHandler.sendMenuProperty(player, this.containerId, 1, this.prevMaxEnergy);
        }
    }

    @Override
    public boolean clickMenuButton(Player pPlayer, int id) {
        if (0 <= id && id < 3) {
            this.machine.setRedstoneMode(id);
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.machine.stillValid(player);
    }
}
