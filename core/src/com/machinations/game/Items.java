package com.machinations.game;

import java.util.List;
import java.util.Map;

public final class Items {

    private Items() {
        // Namespace for the item subsystem; no Items instance is needed.
    }

    // -------------------------------------------------------------------------
    // Item categories
    // -------------------------------------------------------------------------

    public enum ItemKind {
        CONSUMABLE,
        ARMOR,
        WEAPON,
        MISC,
        KEY_ITEM
    }

    // -------------------------------------------------------------------------
    // Effect vocabulary
    // -------------------------------------------------------------------------

    public enum ItemEffectId {
        MODIFY_HP(1),           // amount
        MODIFY_HPBASE(1),       // amount of maximum HP
        MODIFY_BASESTAT(2);     // stat ID, amount

        private final int argumentCount;

        ItemEffectId(int argumentCount) {
            this.argumentCount = argumentCount;
        }

        public int getArgumentCount() {
            return argumentCount;
        }
    }

    // Attribute IDs follow PlayerCharacter's constructor order:
    // 1 = STR, 2 = DEX, 3 = CON, 4 = INT, 5 = WIS, 6 = CHA, 7 = COM.

    public static class ItemEffect {
        private final ItemEffectId effectId;
        private final int[] arguments;

        public ItemEffect(ItemEffectId effectId, int... arguments) {
            if (effectId == null) {
                throw new IllegalArgumentException("Effect ID cannot be null.");
            }

            if (arguments == null ||
                    arguments.length != effectId.getArgumentCount()) {
                throw new IllegalArgumentException(
                        effectId + " requires " + effectId.getArgumentCount() + " arguments."
                );
            }

            if (effectId == ItemEffectId.MODIFY_BASESTAT &&
                    (arguments[0] < 1 || arguments[0] > 7)) {
                throw new IllegalArgumentException("Invalid stat ID: " + arguments[0]);
            }

            this.effectId = effectId;
            this.arguments = arguments.clone();
        }

        public ItemEffectId getEffectId() {
            return effectId;
        }

        public int getArgument(int index) {
            return arguments[index];
        }
    }

    // -------------------------------------------------------------------------
    // Shared item definitions
    // -------------------------------------------------------------------------

    public static class ItemDefinition {
        public final String id;
        public final String name;
        public final String description;
        public final ItemKind kind;

        // Stacking
        public final boolean stackable;
        public final int maxStack;

        // Use / equip behaviour
        public final boolean consumable;
        public final boolean equipable;

        // Effects applied on use, in the specified order.
        public final List<ItemEffect> onUseEffects;

        // Legacy armour field; retain until equipment is integrated.
        public final String armorType;

        public ItemDefinition(String id,
                              String name,
                              String description,
                              ItemKind kind,
                              boolean stackable,
                              int maxStack,
                              boolean consumable,
                              boolean equipable,
                              List<ItemEffect> onUseEffects,
                              String armorType) {
            if (maxStack < 1 || (!stackable && maxStack != 1)) {
                throw new IllegalArgumentException("Invalid stack size for " + id);
            }

            this.id = id;
            this.name = name;
            this.description = description;
            this.kind = kind;
            this.stackable = stackable;
            this.maxStack = maxStack;
            this.consumable = consumable;
            this.equipable = equipable;
            this.onUseEffects = List.copyOf(onUseEffects);
            this.armorType = armorType;
        }
    }

    // -------------------------------------------------------------------------
    // Individual stacks stored in an inventory
    // -------------------------------------------------------------------------

    public static class ItemStack {
        public final String itemId;
        public int quantity;
        public boolean equipped;

        public ItemStack(String itemId, int quantity) {
            this.itemId = itemId;
            this.quantity = quantity;
            this.equipped = false;
        }
    }

    // -------------------------------------------------------------------------
    // Effect execution
    // -------------------------------------------------------------------------

    public static class ItemEffectRegistry {

        /**
         * Validate every supported effect before applying any of them.
         * Returning true allows the inventory to consume the item.
         * This is not a general rollback system for future effect types.
         */
        public boolean applyAll(List<ItemEffect> effects, PlayerCharacter pc, Log log) {
            if (effects == null || effects.isEmpty() || pc == null) {
                return false;
            }

            long projectedMaxHP = pc.getMaxHP();
            long[] projectedStats = {
                    pc.getStrScore(), pc.getDexScore(), pc.getConScore(),
                    pc.getIntScore(), pc.getWisScore(), pc.getChaScore(), pc.getComScore()
            };

            for (ItemEffect effect : effects) {
                if (effect == null) {
                    return false;
                }

                switch (effect.getEffectId()) {
                    case MODIFY_HPBASE:
                        projectedMaxHP += effect.getArgument(0);
                        if (projectedMaxHP < 1 || projectedMaxHP > Integer.MAX_VALUE) {
                            if (log != null) {
                                log.addEntry(pc.getName() + " cannot use this item: invalid maximum HP.");
                            }
                            return false;
                        }
                        break;

                    case MODIFY_BASESTAT:
                        int index = effect.getArgument(0) - 1;
                        projectedStats[index] += effect.getArgument(1);
                        if (projectedStats[index] < Integer.MIN_VALUE ||
                                projectedStats[index] > Integer.MAX_VALUE) {
                            return false;
                        }
                        break;

                    case MODIFY_HP:
                        // The existing character setter clamps current HP.
                        break;

                    default:
                        return false;
                }
            }

            for (ItemEffect effect : effects) {
                applyEffect(effect, pc, log);
            }

            return true;
        }

        private void applyEffect(ItemEffect effect, PlayerCharacter pc, Log log) {
            switch (effect.getEffectId()) {
                case MODIFY_HP:
                    int oldHP = pc.getHealth();
                    long newHP = (long) oldHP + effect.getArgument(0);
                    pc.setHealth((int) Math.max(0L, Math.min(newHP, pc.getMaxHP())));

                    if (log != null) {
                        log.addEntry(pc.getName() + " HP changed by " + (pc.getHealth() - oldHP) + ".");
                    }
                    break;

                case MODIFY_HPBASE:
                    pc.setMaxHP(pc.getMaxHP() + effect.getArgument(0));
                    if (log != null) {
                        log.addEntry(pc.getName() + " maximum HP changed by " + effect.getArgument(0) + ".");
                    }
                    break;

                case MODIFY_BASESTAT:
                    int stat = effect.getArgument(0);
                    int amount = effect.getArgument(1);
                    String statName = modifyBaseStat(pc, stat, amount);
                    if (log != null) {
                        log.addEntry(pc.getName() + " " + statName + " changed by " + amount + ".");
                    }
                    break;

                default:
                    throw new IllegalStateException("Unsupported item effect.");
            }
        }

        // These modify the live character, not its creation-time base snapshot.
        private String modifyBaseStat(PlayerCharacter pc, int stat, int amount) {
            switch (stat) {
                case 1:
                    pc.setStrScore(pc.getStrScore() + amount);
                    return "Strength";
                case 2:
                    pc.setDexScore(pc.getDexScore() + amount);
                    return "Dexterity";
                case 3:
                    pc.setConScore(pc.getConScore() + amount);
                    return "Constitution";
                case 4:
                    pc.setIntScore(pc.getIntScore() + amount);
                    return "Intelligence";
                case 5:
                    pc.setWisScore(pc.getWisScore() + amount);
                    return "Wisdom";
                case 6:
                    pc.setChaScore(pc.getChaScore() + amount);
                    return "Charisma";
                case 7:
                    pc.setComScore(pc.getComScore() + amount);
                    return "Comeliness";
                default:
                    throw new IllegalArgumentException("Invalid stat ID: " + stat);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Item catalogue -- add new items here
    // -------------------------------------------------------------------------

    public static class ItemRegistry {
        private final Map<String, ItemDefinition> registry;

        public ItemRegistry() {
            // Map.ofEntries allows more than ten items, unlike Map.of.
            registry = Map.ofEntries(
                    entry(new ItemDefinition(
                            "MEDKIT",
                            "Medkit",
                            "Restores a small amount of HP.",
                            ItemKind.CONSUMABLE,
                            true, 10,
                            true, false,
                            List.of(
                                    new ItemEffect(ItemEffectId.MODIFY_HP, 5)
                            ),
                            null
                    )),

                    entry(new ItemDefinition(
                            "ARMOR_LIGHT",
                            "Light Armour",
                            "Basic protective gear.",
                            ItemKind.ARMOR,
                            false, 1,
                            false, true,
                            List.of(),
                            "Light"
                    )),

                    entry(new ItemDefinition(
                            "STEROIDS",
                            "Industrial Strength Steroids",
                            "Gain 3 Strength at the cost of 5 maximum HP.",
                            ItemKind.CONSUMABLE,
                            true, 5,
                            true, false,
                            List.of(
                                    new ItemEffect(ItemEffectId.MODIFY_BASESTAT, 1, 3),
                                    new ItemEffect(ItemEffectId.MODIFY_HPBASE, -5)
                            ),
                            null
                    ))
            );
        }

        // Use the item's own ID as the map key, avoiding duplicated ID strings.
        private static Map.Entry<String, ItemDefinition> entry(ItemDefinition definition) {
            return Map.entry(definition.id, definition);
        }

        public ItemDefinition get(String id) {
            return registry.get(id);
        }
    }
}
