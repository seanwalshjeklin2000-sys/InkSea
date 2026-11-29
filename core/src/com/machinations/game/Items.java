package com.machinations.game;

import java.util.List;
import java.util.Map;

public final class Items {
    public static final int GP = 100; ///This basically makes it so we can have fractional shit, annoying side, we have to have our stuff written as "X * GP" instead of just X
    private Items() {
        // Namespace for the item subsystem; no Items instance is needed.

    }
    public static String formatMoney(int amount) {
        return String.format(
                java.util.Locale.ROOT,
                "%.2f GP",
                amount / 100.0
        );///This is for rendering aforementioned fractional shit, consider

      ///  Items.formatMoney(party.getMoney()); Let's us display the parties money


        ///Or displaying an item's price:
        ///Items.formatMoney(def.cost); Lets us display the price of an item by grabbing it's cost argument
        ///Fucking, not argument, is it argument? The, the data attatched to a given class, yeah, those are arguments
    }

    // -------------------------------------------------------------------------
    // Item categories
    // -------------------------------------------------------------------------

    public enum ItemKind {
        CONSUMABLE,
        ARMOR,
        WEAPON,
        ACCESSORY,
        FORCEFIELD,
        MISC,
        KEY_ITEM
    }

    // -------------------------------------------------------------------------
    // Effect vocabulary
    // -------------------------------------------------------------------------

    public enum ItemEffectId {
        MODIFY_HP(1),
        MODIFY_HPBASE(1),
        MODIFY_BASESTAT(2),
        MODIFY_RANGEDDEFENCE(1),
        MODIFY_CLOSEDEFENCE(1);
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
        public final int cost;

        // Stacking
        public final boolean stackable;
        public final int maxStack;

        // Use / equip behaviour
        public final boolean consumable;
        public final boolean equipable;

        // Effects applied on use, in the specified order.
        public final List<ItemEffect> onUseEffects;
        public final List<ItemEffect> whileEquippedEffects;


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
                              int cost,
                              List<ItemEffect> onUseEffects, List<ItemEffect> whileEquippedEffects,
                              String armorType) {
            this.whileEquippedEffects = List.copyOf(whileEquippedEffects);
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
            this.cost = cost;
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
            registry = Map.ofEntries(

                    entry(new ItemDefinition(
                            "MEDKIT",
                            "Medkit",
                            "Restores a small amount of HP.",
                            ItemKind.CONSUMABLE,
                            true, 10,
                            true, false,
                            5,
                            List.of(
                                    new ItemEffect(
                                            ItemEffectId.MODIFY_HP, 5
                                    )
                            ),
                            List.of(),
                            null
                    )),

                    entry(new ItemDefinition(
                            "ARMOR_LIGHT",
                            "Light Armour",
                            "Basic protective gear.",
                            ItemKind.ARMOR,
                            false, 1,
                            false, true,
                            50,
                            List.of(),
                            List.of(),
                            "Light"
                    )),

                    entry(new ItemDefinition(
                            "STEROIDS",
                            "CandleBurners Muscle Bolster Injectable Solution (Steroids)",
                            "Look, you could live forever, sure, you could live forever with tubes going through you, stuck in a chair, or, you could inject this vial, lift trucks for the rest of your life, and die like a fucking hero, your choice. Gain 3 Strength at the cost of 5 maximum HP.",
                            ItemKind.CONSUMABLE,
                            true, 5,
                            true, false,
                            20,
                            List.of(
                                    new ItemEffect(ItemEffectId.MODIFY_BASESTAT, 1, 3),
                                    new ItemEffect(ItemEffectId.MODIFY_HPBASE, -5)
                            ),
                            List.of(),
                            null
                    )),

                    entry(new ItemDefinition(
                            "ENLIGHTENDRUG",
                            "Bottled Intelligence",
                            "Made by the NeuroPlaytiscity Group, the back reads: Did you notice yourself pulling out a finger to read this? If so, consider purchasing it, Bottled Intelligence has been shown to improve even the dullest mind, to a razor sharp machine of data processing. Gain 3 Intelligence at the cost of 5 maximum HP.",
                            ItemKind.CONSUMABLE,
                            true, 5,
                            true, false,
                            20*GP,
                            List.of(
                                    new ItemEffect(ItemEffectId.MODIFY_BASESTAT, 4, 3),
                                    new ItemEffect(ItemEffectId.MODIFY_HPBASE, -5)
                            ),
                            List.of(),
                            null
                    )),

                    entry(new ItemDefinition(
                            "CLAVICULAR",
                            "Transcendence, by The Beautiful Ones.",
                            "Looks are subjective? Think again. This disposable cannister of nano bots will chip away at whatever you have into a perfect statue of aesthetic perfection. And You. Will. Look. Stunning.  Gain 3 Comeliness at the cost of 5 maximum HP.",
                            ItemKind.CONSUMABLE,
                            true, 5,
                            true, false,
                            20*GP,
                            List.of(
                                    new ItemEffect(ItemEffectId.MODIFY_BASESTAT, 1, 3),
                                    new ItemEffect(ItemEffectId.MODIFY_HPBASE, -5)
                            ),
                            List.of(),
                            null
                    )),

                    entry(new ItemDefinition(
                            "DEFLECTOR_LIGHT",
                            "Barginz Barrry's Light Deflector",
                            "No i mean, not, the wavelength light, you know, light, like weight? No it's not a fucking diet pill, look:"
                                    + "\nGain +1 Ranged Defence whilst equipped.",
                            ItemKind.FORCEFIELD,
                            false, 1,
                            false, true,
                            5,
                            List.of(),
                            List.of(
                                    new ItemEffect(
                                            ItemEffectId.MODIFY_RANGEDDEFENCE, 1
                                    )
                            ),
                            null
                    )),

                    entry(new ItemDefinition(
                            "DEFLECTOR_MEDIUM",
                            "ProteCo Medium Deflector",
                            "A simple, middle of the road, working man's device to prevent foreign objects from mangling his face, Brought to you by ProteCo, Proteco: Why Die?"
                                    + "\nGain +2 Ranged Defence whilst equipped.",
                            ItemKind.FORCEFIELD,
                            false, 1,
                            false, true,
                            100,
                            List.of(),
                            List.of(
                                    new ItemEffect(
                                            ItemEffectId.MODIFY_RANGEDDEFENCE, 2
                                    )
                            ),
                            null
                    )),

                    entry(new ItemDefinition(
                            "DEFLECTOR_HEAVY",
                            "ProteCo Heavy Ship Asteroid Hull Protector",
                            "Heavy deflectors are usually used by Star Ships in order to keep particularly sharp, huge asteroids from hitting their hull, you have decided to apply it to yourself, will it work? Almost certainly!"
                                    + "\nGain +3 Ranged Defence whilst equipped.",
                            ItemKind.FORCEFIELD,
                            false, 1,
                            false, true,
                            500*GP,
                            List.of(),
                            List.of(
                                    new ItemEffect(
                                            ItemEffectId.MODIFY_RANGEDDEFENCE, 3
                                    )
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
