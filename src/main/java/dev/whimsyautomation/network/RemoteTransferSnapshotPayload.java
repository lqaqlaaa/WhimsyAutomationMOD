package dev.whimsyautomation.network;

import dev.whimsyautomation.remote.RemoteTransferNetworkData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

public record RemoteTransferSnapshotPayload(CompoundTag data) implements CustomPacketPayload {
    private static final int MAX_INVENTORY_SNAPSHOT_SLOTS = 512;
    public static final Type<RemoteTransferSnapshotPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("whimsy_automation", "remote_transfer_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RemoteTransferSnapshotPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> buf.writeNbt(p.data()), RemoteTransferSnapshotPayload::decode);
    private static RemoteTransferSnapshotPayload decode(RegistryFriendlyByteBuf buf) {
        CompoundTag tag = buf.readNbt();
        return new RemoteTransferSnapshotPayload(tag == null ? new CompoundTag() : tag);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static RemoteTransferSnapshotPayload from(RemoteTransferNetworkData source, UUID owner) {
        CompoundTag root = new CompoundTag();
        net.minecraft.nbt.ListTag networks = new net.minecraft.nbt.ListTag();
        for (var network : source.networks()) {
            if (!network.owner().equals(owner)) continue;
            CompoundTag n = new CompoundTag();
            n.putUUID("Id", network.id()); n.putString("Name", network.name());
            n.putBoolean("MemberBordersVisible", network.memberBordersVisible());
            net.minecraft.nbt.ListTag members = new net.minecraft.nbt.ListTag();
            for (var member : network.members()) {
                CompoundTag m = new CompoundTag();
                m.putUUID("Id", member.id()); m.putString("Dimension", member.dimension().location().toString());
                m.putLong("Pos", member.pos().asLong()); m.putString("Kind", member.kind().name());
                m.putString("Block", member.blockId());
                m.putInt("Slot", member.slotIndex());
                m.putInt("Face", member.face() == null ? -1 : member.face().ordinal());
                members.add(m);
            }
            n.put("Members", members);
            net.minecraft.nbt.ListTag links = new net.minecraft.nbt.ListTag();
            for (var link : network.connections()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Id", link.id()); c.putUUID("Source", link.sourceMember());
                c.putUUID("Target", link.targetMember()); c.putString("Direction", link.direction().name());
                c.putBoolean("Enabled", link.enabled());
                c.putBoolean("ShowLine", link.lineVisible());
                c.putString("InputMode", link.inputFilter().mode().name());
                c.putBoolean("InputExact", link.inputFilter().exactComponents());
                c.putBoolean("InputIgnoreDurability", link.inputFilter().ignoreDurability());
                c.putBoolean("InputIgnoreNbt", link.inputFilter().ignoreNbt());
                c.putBoolean("InputMatchTags", link.inputFilter().matchTags());
                c.putString("InputItems", link.inputFilter().items().stream().map(s -> s.contains("|") ? s.substring(0, s.indexOf('|')) : s).distinct().collect(java.util.stream.Collectors.joining(",")));
                c.putString("OutputMode", link.outputFilter().mode().name());
                c.putBoolean("OutputExact", link.outputFilter().exactComponents());
                c.putBoolean("OutputIgnoreDurability", link.outputFilter().ignoreDurability());
                c.putBoolean("OutputIgnoreNbt", link.outputFilter().ignoreNbt());
                c.putBoolean("OutputMatchTags", link.outputFilter().matchTags());
                c.putString("OutputItems", link.outputFilter().items().stream().map(s -> s.contains("|") ? s.substring(0, s.indexOf('|')) : s).distinct().collect(java.util.stream.Collectors.joining(",")));
                links.add(c);
            }
            n.put("Connections", links);

            net.minecraft.nbt.ListTag slotBindings = new net.minecraft.nbt.ListTag();
            for (var binding : network.slotBindings()) {
                CompoundTag slot = new CompoundTag();
                slot.putUUID("Id", binding.id());
                slot.putUUID("Workstation", binding.workstationMember());
                slot.putInt("WorkstationSlot", binding.workstationSlot());
                slot.putString("Direction", binding.direction().name());
                slot.putUUID("Target", binding.targetMember());
                slot.putInt("TargetFace", binding.targetFace() == null ? -1 : binding.targetFace().ordinal());
                slot.putInt("TargetSlot", binding.targetSlot());
                slot.putBoolean("Enabled", binding.enabled());
                slotBindings.add(slot);
            }
            n.put("SlotBindings", slotBindings);
            net.minecraft.nbt.ListTag slotFilters = new net.minecraft.nbt.ListTag();
            for (var filterEntry : network.slotFilters().entrySet()) {
                String[] key = filterEntry.getKey().split(":", 2);
                if (key.length != 2) continue;
                try {
                    CompoundTag filterTag = new CompoundTag();
                    filterTag.putUUID("Workstation", UUID.fromString(key[0]));
                    filterTag.putInt("Slot", Integer.parseInt(key[1]));
                    var filter = filterEntry.getValue();
                    filterTag.putString("Mode", filter.mode().name());
                    filterTag.putBoolean("Exact", filter.exactComponents());
                    filterTag.putBoolean("IgnoreDurability", filter.ignoreDurability());
                    filterTag.putBoolean("IgnoreNbt", filter.ignoreNbt());
                    filterTag.putBoolean("MatchTags", filter.matchTags());
                    net.minecraft.nbt.ListTag filterItems = new net.minecraft.nbt.ListTag();
                    for (String item : filter.items()) filterItems.add(net.minecraft.nbt.StringTag.valueOf(item));
                    filterTag.put("Items", filterItems);
                    slotFilters.add(filterTag);
                } catch (RuntimeException ignored) {}
            }
            n.put("SlotFilters", slotFilters);
            networks.add(n);
        }
        root.put("Networks", networks);
        return new RemoteTransferSnapshotPayload(root);
    }

    /** Snapshot marker used after a successful world interaction that should return to the network UI. */
    public static RemoteTransferSnapshotPayload openConfigurator(RemoteTransferNetworkData source, UUID owner) {
        CompoundTag root = from(source, owner).data().copy();
        root.putBoolean("OpenConfigurator", true);
        return new RemoteTransferSnapshotPayload(root);
    }

    /** Adds a server-authoritative view of the selected member's real ItemHandler slots. */
    public static RemoteTransferSnapshotPayload withInventory(RemoteTransferNetworkData source,
                                                                ServerPlayer player,
                                                                UUID networkId, UUID memberId) {
        CompoundTag inventory = new CompoundTag();
        inventory.putBoolean("Available", false);
        var network = source.getNetwork(networkId);
        var member = network == null || !network.owner().equals(player.getUUID()) ? null
                : network.members().stream().filter(m -> m.id().equals(memberId)).findFirst().orElse(null);
        if (member != null) {
            var level = player.server.getLevel(member.dimension());
            if (level != null && level.hasChunkAt(member.pos())) {
                var blockEntity = level.getBlockEntity(member.pos());
                net.neoforged.neoforge.items.IItemHandler handler = null;
                // Our machines expose a stable raw inventory for slot binding.
                // Their automation capabilities are intentionally filtered and
                // compacted, so those capability indices are not GUI slot indices.
                if (blockEntity instanceof dev.whimsyautomation.remote.RemoteTransferInventoryProvider provider) {
                    handler = provider.getRemoteTransferInventory();
                } else {
                    handler = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                            member.pos(), null);
                    if (handler == null) {
                        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
                            handler = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                                    member.pos(), side);
                            if (handler != null) break;
                        }
                    }
                }
                if (handler != null) {
                    if (blockEntity instanceof dev.whimsyautomation.remote.RemoteTransferInventoryProvider) {
                        source.setMemberKind(networkId, member.id(),
                                RemoteTransferNetworkData.EndpointKind.WORKSTATION);
                    }
                    inventory.putBoolean("Available", true);
                    inventory.putBoolean("Storage", true);
                    inventory.putUUID("Member", member.id());
                    inventory.putString("Block", member.blockId());
                    int snapshotSlots = Math.min(handler.getSlots(), MAX_INVENTORY_SNAPSHOT_SLOTS);
                    inventory.putInt("TotalSlots", handler.getSlots());
                    inventory.putBoolean("Truncated", handler.getSlots() > snapshotSlots);
                    int[] menuX = new int[snapshotSlots];
                    int[] menuY = new int[snapshotSlots];
                    boolean[] menuMapped = new boolean[snapshotSlots];
                    if (!(blockEntity instanceof dev.whimsyautomation.remote.RemoteTransferInventoryProvider)
                            && blockEntity instanceof MenuProvider provider) {
                        try {
                            AbstractContainerMenu menu = provider.createMenu(0, player.getInventory(), player);
                            if (menu != null) {
                                for (Slot menuSlot : menu.slots) {
                                    int inventoryIndex = -1;
                                    if (menuSlot instanceof SlotItemHandler itemSlot
                                            && itemSlot.getItemHandler() == handler) {
                                        inventoryIndex = itemSlot.getSlotIndex();
                                    } else if (menuSlot.container == blockEntity) {
                                        inventoryIndex = menuSlot.getContainerSlot();
                                    }
                                    if (inventoryIndex >= 0 && inventoryIndex < snapshotSlots) {
                                        menuX[inventoryIndex] = menuSlot.x;
                                        menuY[inventoryIndex] = menuSlot.y;
                                        menuMapped[inventoryIndex] = true;
                                    }
                                }
                            }
                        } catch (RuntimeException ignored) {
                            // Some modded menus require their own open context. In that
                            // case the generic indexed layout below remains available.
                        }
                    }
                    boolean completeMenuLayout = snapshotSlots > 0;
                    for (boolean mapped : menuMapped) completeMenuLayout &= mapped;
                    inventory.putBoolean("MenuLayout", completeMenuLayout);
                    net.minecraft.nbt.ListTag slots = new net.minecraft.nbt.ListTag();
                    for (int i = 0; i < snapshotSlots; i++) {
                        net.minecraft.world.item.ItemStack stack = handler.getStackInSlot(i);
                        CompoundTag slot = new CompoundTag();
                        slot.putInt("Index", i);
                        slot.putString("Item", stack.isEmpty() ? "" :
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                        if (handler instanceof dev.whimsyautomation.util.LongCountItemStackHandler longHandler) {
                            slot.putLong("Count", longHandler.getStoredCount(i));
                        } else {
                            slot.putLong("Count", stack.getCount());
                        }
                        boolean inputRole = false;
                        boolean outputRole = false;
                        String blockId = member.blockId();
                        if (blockId.equals("minecraft:furnace") || blockId.equals("minecraft:blast_furnace")
                                || blockId.equals("minecraft:smoker")) {
                            inputRole = i == 0 || i == 1;
                            outputRole = i == 2;
                        } else if (blockId.equals("whimsy_automation:deconstruction_table")
                                || blockId.equals("whimsy_automation:enchantment_extractor")) {
                            inputRole = i == 0;
                            outputRole = i > 0;
                        } else if (blockId.equals("whimsy_automation:enchantment_conversion_table")) {
                            inputRole = i == 0;
                            outputRole = i == 1;
                        } else {
                            net.minecraft.world.item.ItemStack[] probes = {
                                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE),
                                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL),
                                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT),
                                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET)
                            };
                            int accepted = 0;
                            for (var probe : probes) {
                                try {
                                    if (handler.isItemValid(i, probe)
                                            && (stack.isEmpty() || net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack, probe))) {
                                        accepted++;
                                    }
                                } catch (RuntimeException ignored) {}
                            }
                            inputRole = accepted > 0 && accepted < probes.length;
                            outputRole = accepted == 0;
                        }
                        slot.putBoolean("InputRole", inputRole);
                        slot.putBoolean("OutputRole", outputRole);
                        if (completeMenuLayout) {
                            slot.putInt("GuiX", menuX[i]);
                            slot.putInt("GuiY", menuY[i]);
                        }
                        slots.add(slot);
                    }
                    inventory.put("Slots", slots);
                }
            }
        }
        CompoundTag root = from(source, player.getUUID()).data().copy();
        root.put("Inventory", inventory);
        return new RemoteTransferSnapshotPayload(root);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> {
            context.enqueueWork(() -> {
                if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return;
                try {
                    Class<?> client = Class.forName("dev.whimsyautomation.client.RemoteTransferClient");
                    client.getMethod("applySnapshot", CompoundTag.class).invoke(null, payload.data());
                } catch (ReflectiveOperationException exception) {
                    throw new IllegalStateException("Unable to update remote transfer screen", exception);
                }
            });
        });
    }
}
