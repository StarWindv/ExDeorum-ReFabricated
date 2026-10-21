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

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.starwindv.exdeorum.ExDeorum;
import top.starwindv.exdeorum.blockentity.MechanicalSieveBlockEntity;
import top.starwindv.exdeorum.compat.UpgradeInterop;
import top.starwindv.exdeorum.registry.EMenus;
import top.starwindv.exdeorum.recipe.RecipeUtil;

public class MechanicalSieveMenu extends AbstractMachineMenu<MechanicalSieveBlockEntity> {
    private static final Identifier EMPTY_SLOT_MESH = ExDeorum.loc("container/slot/empty_slot_mesh");
    private static final int NUM_SLOTS = 22; // input + mesh, 20 output slots

    public MechanicalSieveMenu(int containerId, Inventory playerInventory, MachineData data) {
        this(containerId, playerInventory, (MechanicalSieveBlockEntity) readPayload(playerInventory, data));
    }

    public MechanicalSieveMenu(int containerId, Inventory playerInventory, MechanicalSieveBlockEntity sieve) {
        super(EMenus.MECHANICAL_SIEVE.get(), containerId, playerInventory, sieve);

        // input slot
        addSlot(sieve.inventory.createSlot(0, 26, 30));
        // mesh slot
        addSlot(sieve.inventory.createSlot(1, 26, 53).setBackground(EMPTY_SLOT_MESH));
        // output slots
        for (int r = 0; r < 4; ++r) {
            for (int c = 0; c < 5; ++c) {
                addSlot(sieve.inventory.createSlot(2 + r * 5 + c, 80 + c * 18, 15 + r * 18));
            }
        }
        addPlayerSlots(playerInventory, 91);
        // Upgrade column last, so the shift-click index math above is unaffected
        addUpgradeSlots(sieve);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int clickedSlot) {
        var stack = ItemStack.EMPTY;
        var slot = this.slots.get(clickedSlot);

        if (slot.hasItem()) {
            var clickedStack = slot.getItem();
            stack = clickedStack.copy();

            // Upgrade column sits after the player slots; route upgrades in and out of it, then
            // return, so this never falls through into the legacy input/output chain below.
            if (UpgradeInterop.isLoaded()) {
                int upgradeStart = NUM_SLOTS + PLAYER_SLOTS;
                boolean moved;

                if (clickedSlot >= upgradeStart) { // moving out of an upgrade slot
                    moved = moveItemStackTo(clickedStack, NUM_SLOTS, NUM_SLOTS + PLAYER_SLOTS, false);
                } else if (UpgradeInterop.isUpgrade(clickedStack)) { // attempting to move into the upgrade column
                    moved = moveItemStackTo(clickedStack, upgradeStart, upgradeStart + UpgradeInterop.UPGRADE_SLOT_COUNT, false);
                } else {
                    moved = false;
                }

                if (clickedSlot >= upgradeStart || UpgradeInterop.isUpgrade(stack)) {
                    if (!moved) {
                        return ItemStack.EMPTY;
                    }
                    if (clickedStack.isEmpty()) {
                        slot.set(ItemStack.EMPTY);
                    }
                    slot.setChanged();
                    slot.onTake(player, clickedStack);
                    broadcastChanges();
                    return stack;
                }
            }

            if (clickedSlot > 1 && clickedSlot < NUM_SLOTS) { // moving out of output slots
                if (!moveItemStackTo(clickedStack, NUM_SLOTS, PLAYER_SLOTS + NUM_SLOTS, true)) {
                    return ItemStack.EMPTY;
                }
            } else if (clickedSlot < 2) { // moving out of input/mesh slot
                if (!moveItemStackTo(clickedStack, NUM_SLOTS, NUM_SLOTS + PLAYER_SLOTS, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (RecipeUtil.isSieveableInput(clickedStack)) { // attempting to move into input slot
                if (!moveItemStackTo(clickedStack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            }  else if (this.machine.getLogic().isValidMesh(clickedStack)) { // attempting to move into mesh slot
                if (!moveItemStackTo(clickedStack, 1, 2, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (clickedSlot < NUM_SLOTS + 27) { // attempting to move from inventory to hotbar
                if (!moveItemStackTo(clickedStack, NUM_SLOTS + 27, NUM_SLOTS + PLAYER_SLOTS, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (clickedSlot < NUM_SLOTS + PLAYER_SLOTS) { // attempting to move from hotbar to inventory
                if (!moveItemStackTo(clickedStack, NUM_SLOTS, NUM_SLOTS + 27, false)) {
                    return ItemStack.EMPTY;
                }
            }

            if (clickedStack.isEmpty()) {
                slot.set(ItemStack.EMPTY);
            }
            slot.setChanged();
            if (clickedStack.getCount() == stack.getCount()) {
                return ItemStack.EMPTY;
            }
            slot.onTake(player, clickedStack);
            broadcastChanges();
        }

        return stack;
    }
}
