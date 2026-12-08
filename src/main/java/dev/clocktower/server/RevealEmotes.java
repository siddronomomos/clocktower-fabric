package dev.clocktower.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What each character's emote brings into the world at the grimoire's reveal: what the figure holds or wears while it
 * acts its character out, and the sounds and sparks on the emote's three beats. The acting itself is the animation
 * pack's (a clip a character: {@link Ending#revealClip}); without the pack the figure stands still, and this is all
 * there is.
 *
 * <p>A character without an emote of its own (one from a homebrew script) gets its type's.
 */
final class RevealEmotes {
	/** A sound, and sparks if any, on one of an emote's beats (1, 2 or 3), at the figure. */
	record Cue(int beat, String sound, double pitch, String particle, int count) {
	}

	/**
	 * A character's emote in the world.
	 *
	 * @param hand what the figure holds in its right hand (an item's id, with its components if it has any), or null
	 * @param off  what it holds in its left hand, or null
	 * @param hat  what it wears on its head, or null
	 */
	record Emote(String hand, String off, String hat, List<Cue> cues) {
		/** The figure's equipment, as the data of a summoned figure has it; empty when it has none. */
		String equipment() {
			List<String> slots = new ArrayList<>();
			if (hand != null) {
				slots.add("mainhand:" + item(hand));
			}
			if (off != null) {
				slots.add("offhand:" + item(off));
			}
			if (hat != null) {
				slots.add("head:" + item(hat));
			}
			return slots.isEmpty() ? "" : ",equipment:{" + String.join(",", slots) + "}";
		}

		private static String item(String id) {
			// "potion{...}" carries its own components; anything else is a plain item.
			int data = id.indexOf('{');
			return data < 0 ? "{id:\"minecraft:" + id + "\",count:1}"
				: "{id:\"minecraft:" + id.substring(0, data) + "\",count:1,components:" + id.substring(data) + "}";
		}
	}

	private static final Map<String, Emote> BY_ROLE = new HashMap<>();
	private static final Map<String, Emote> BY_TYPE = new HashMap<>();

	private RevealEmotes() {
	}

	/** Builds one emote, and puts it in the book as it goes: {@code role("chef").hand("stick").cue(1, "...", 1, "smoke", 8)}. */
	private static final class Maker {
		private final Map<String, Emote> book;
		private final String id;
		private String hand;
		private String off;
		private String hat;
		private final List<Cue> cues = new ArrayList<>();

		Maker(Map<String, Emote> book, String id) {
			this.book = book;
			this.id = id;
			if (book.containsKey(id)) {
				throw new IllegalStateException("two emotes for " + id);
			}
			write();
		}

		private Maker write() {
			book.put(id, new Emote(hand, off, hat, List.copyOf(cues)));
			return this;
		}

		/** What the figure holds in its right hand. */
		Maker hand(String item) {
			hand = item;
			return write();
		}

		/** What it holds in its left hand. */
		Maker off(String item) {
			off = item;
			return write();
		}

		/** What it wears on its head. */
		Maker hat(String item) {
			hat = item;
			return write();
		}

		/** A sound on a beat, with sparks. */
		Maker cue(int beat, String sound, double pitch, String particle, int count) {
			if (beat < 1 || beat > 3) {
				throw new IllegalArgumentException(id + ": an emote has three beats");
			}
			cues.add(new Cue(beat, sound, pitch, particle, count));
			return write();
		}

		/** A sound on a beat. */
		Maker cue(int beat, String sound, double pitch) {
			return cue(beat, sound, pitch, null, 0);
		}
	}

	private static Maker type(String type) {
		return new Maker(BY_TYPE, type);
	}

	private static Maker role(String id) {
		return new Maker(BY_ROLE, id);
	}

	/** A potion of a colour (red, green and blue, each 0 to 255). */
	private static String potion(int red, int green, int blue) {
		return "potion{\"minecraft:potion_contents\":{custom_color:" + (red << 16 | green << 8 | blue) + "}}";
	}

	/** Crumbs of a block, as sparks. */
	private static String bits(String block) {
		return "block{block_state:\"minecraft:" + block + "\"}";
	}

	/** A puff of coloured dust, as sparks (red, green and blue, each 0 to 1). */
	private static String dust(double red, double green, double blue) {
		return "dust{color:[" + red + "," + green + "," + blue + "],scale:1.2}";
	}

	static {
		// Anyone without an emote of their own: a wave, a shrug, a bow, by what they are.
		type("townsfolk").cue(1, "entity.villager.celebrate", 1.1, "happy_villager", 8);
		type("outsider").cue(1, "entity.villager.ambient", 0.9, "happy_villager", 6);
		type("minion").cue(2, "entity.vex.ambient", 0.8, "smoke", 10);
		type("demon").cue(1, "entity.ghast.warn", 0.7, "flame", 16);
		type("traveller").cue(3, "entity.wandering_trader.yes", 1, "happy_villager", 6);
		troubleBrewing();
		badMoonRising();
		sectsAndViolets();
		carouselTownsfolk();
		carouselOutsiders();
		carouselMinions();
		carouselDemons();
		carouselTravellers();
	}

	private static void troubleBrewing() {
		role("washerwoman").hand("white_carpet").cue(1, "entity.generic.splash", 1.5, "splash", 10).cue(2, "entity.generic.splash", 1.7, "splash", 10)
			.cue(3, "entity.generic.splash", 1.4, "bubble_pop", 8);
		role("librarian").hand("book").cue(1, "item.book.page_turn", 1, "enchant", 12).cue(2, "item.book.page_turn", 1.2).cue(3, "item.book.put", 1);
		role("investigator").hand("spyglass").cue(1, "item.spyglass.use", 1).cue(3, "item.spyglass.stop_using", 1);
		role("chef").hand("stick").off("mushroom_stew").cue(1, "block.brewing_stand.brew", 1.3, "smoke", 8).cue(3, "entity.generic.eat", 1.2, "heart", 3);
		role("empath").cue(1, "block.amethyst_block.chime", 1.2, "heart", 4).cue(2, "block.amethyst_block.chime", 1).cue(3, "block.amethyst_block.chime", 1.5);
		role("fortuneteller").off("heart_of_the_sea").cue(1, "block.enchantment_table.use", 1, "enchant", 20)
			.cue(3, "block.amethyst_block.resonate", 1.4, "witch", 10);
		role("undertaker").hand("iron_shovel").cue(1, "item.shovel.flatten", 0.9, bits("dirt"), 10).cue(2, "item.shovel.flatten", 0.8, bits("dirt"), 10)
			.cue(3, "block.rooted_dirt.place", 0.8);
		role("monk").cue(2, "block.bell.use", 1.6, "end_rod", 6);
		role("ravenkeeper").hand("feather").cue(1, "entity.parrot.ambient", 0.5).cue(3, "entity.parrot.fly", 0.8);
		role("virgin").hand("lily_of_the_valley").cue(1, "block.amethyst_cluster.hit", 1.5, "end_rod", 5);
		role("slayer").hand("crossbow{\"minecraft:charged_projectiles\":[{id:\"minecraft:arrow\",count:1}]}").cue(1, "item.crossbow.loading_end", 1)
			.cue(2, "item.crossbow.shoot", 1, "crit", 12);
		role("soldier").hand("iron_sword").off("shield").hat("iron_helmet").cue(1, "item.shield.block", 1).cue(2, "item.shield.block", 0.9)
			.cue(3, "item.armor.equip_iron", 1);
		role("mayor").off("paper").cue(1, "entity.villager.celebrate", 0.9, "happy_villager", 8).cue(3, "entity.villager.yes", 0.9);

		role("butler").hand("heavy_weighted_pressure_plate").cue(1, "entity.villager.yes", 0.8).cue(3, "block.amethyst_block.hit", 1.6);
		role("drunk").hand("honey_bottle").cue(1, "entity.generic.drink", 1).cue(2, "entity.player.burp", 1).cue(3, "entity.generic.drink", 0.9);
		role("recluse").cue(1, "block.wooden_door.close", 0.9).cue(3, "block.wooden_trapdoor.close", 1.2);
		role("saint").cue(1, "block.amethyst_block.resonate", 1.2, "end_rod", 10).cue(2, "block.amethyst_block.chime", 0.8, "glow", 8);

		role("poisoner").hand(potion(60, 190, 40)).cue(1, "block.brewing_stand.brew", 0.8).cue(2, "item.bottle.empty", 0.8, "item_slime", 6)
			.cue(3, "entity.witch.celebrate", 0.9);
		role("spy").hand("written_book").cue(1, "item.book.page_turn", 0.8).cue(3, "entity.fox.sniff", 1.2);
		role("scarletwoman").off("poppy").cue(2, "block.note_block.harp", 1.8, "heart", 5);
		role("baron").hand("emerald").cue(1, "entity.villager.yes", 0.7).cue(2, "block.amethyst_block.hit", 1.8, "wax_on", 6);

		role("imp").hand("trident").cue(1, "entity.blaze.ambient", 0.8, "flame", 14).cue(2, "entity.witch.celebrate", 0.7, "flame", 14);

		role("thief").off("bundle").cue(2, "item.bundle.insert", 1).cue(3, "block.chest.close", 1.6);
		role("bureaucrat").off("paper").cue(1, "block.wood.place", 1.5).cue(2, "block.wood.place", 1.5).cue(3, "block.wood.place", 1.3);
		role("gunslinger").hand("tripwire_hook").cue(1, "item.crossbow.loading_end", 1.4).cue(2, "entity.firework_rocket.blast", 1.2, "smoke", 8)
			.cue(3, "entity.player.breath", 1.4);
		role("beggar").hand("bowl").cue(1, "entity.villager.ambient", 0.8).cue(2, "block.amethyst_block.hit", 0.9);
		role("scapegoat").cue(1, "entity.goat.ambient", 1).cue(2, "entity.goat.screaming.ambient", 1);
	}

	private static void badMoonRising() {
		role("grandmother").hand("stick").off("white_wool").cue(1, "block.wool.hit", 1.4).cue(2, "block.wool.hit", 1.6)
			.cue(3, "entity.villager.celebrate", 1.3, "heart", 3);
		role("sailor").hand("lead").cue(1, "entity.boat.paddle_water", 1).cue(2, "entity.boat.paddle_water", 1.2).cue(3, "block.wood.place", 0.8);
		role("chambermaid").off("candle").cue(1, "block.wooden_door.open", 1.2).cue(2, "entity.villager.ambient", 1.6).cue(3, "entity.player.breath", 1.5);
		role("exorcist").hand("bell").off("book").cue(1, "block.bell.use", 1.3, "soul", 6).cue(2, "block.bell.use", 1.3, "soul", 6)
			.cue(3, "block.bell.use", 1.0, "soul", 10);
		role("innkeeper").hand(potion(210, 150, 40)).off("flower_pot").cue(1, "item.bottle.empty", 1).cue(2, "block.wood.place", 1.2).cue(3, "entity.villager.yes", 1);
		role("gambler").hand("chiseled_quartz_block").cue(1, "block.bone_block.hit", 1.5).cue(2, "block.bone_block.place", 1.2)
			.cue(3, "block.note_block.pling", 1.5, "happy_villager", 6);
		role("gossip").cue(1, "entity.villager.ambient", 1.7).cue(2, "entity.villager.ambient", 1.9).cue(3, "entity.villager.celebrate", 1.6, "note", 4);
		role("courtier").hand(potion(120, 10, 40)).cue(1, "entity.villager.yes", 0.8).cue(2, "block.amethyst_block.hit", 1.4).cue(3, "entity.generic.drink", 1.2);
		role("professor").hand(potion(90, 220, 220)).cue(1, "block.brewing_stand.brew", 1.5).cue(2, "block.bubble_column.bubble_pop", 1, "bubble_pop", 8)
			.cue(3, "block.respawn_anchor.charge", 1.3, "electric_spark", 10);
		role("minstrel").cue(1, "block.note_block.guitar", 1.0, "note", 3).cue(2, "block.note_block.guitar", 1.26, "note", 3)
			.cue(3, "block.note_block.guitar", 1.5, "note", 4);
		role("tealady").hand("flower_pot").off("bowl").cue(1, "entity.generic.drink", 1.7).cue(2, "block.amethyst_block.hit", 1.9).cue(3, "entity.villager.yes", 1.4);
		role("pacifist").off("white_tulip").cue(1, "entity.villager.no", 1.1).cue(2, "block.wool.place", 1)
			.cue(3, "entity.allay.ambient_without_item", 1, "heart", 3);
		role("fool").hand("carrot_on_a_stick").cue(1, "block.note_block.chime", 1.6).cue(2, "block.note_block.chime", 1.9)
			.cue(3, "entity.witch.celebrate", 1.6, "note", 5);

		role("goon").cue(1, "entity.iron_golem.attack", 0.9).cue(2, "entity.player.attack.strong", 0.8).cue(3, "entity.player.attack.knockback", 0.8, "crit", 6);
		role("lunatic").cue(1, "entity.witch.ambient", 1.5).cue(2, "entity.fox.screech", 1.2).cue(3, "entity.witch.celebrate", 1.3, "end_rod", 6);
		role("tinker").hand("mace").off("cauldron").cue(1, "block.anvil.place", 1.7).cue(2, "entity.generic.explode", 1.6, "poof", 12)
			.cue(3, "entity.villager.no", 1.2, "smoke", 8);
		role("moonchild").cue(1, "block.amethyst_block.resonate", 0.8, "end_rod", 6).cue(2, "block.amethyst_block.chime", 0.6)
			.cue(3, "entity.allay.ambient_with_item", 0.7, "glow", 6);

		role("godfather").hand("stick").cue(1, "block.fire.extinguish", 1.6).cue(2, "entity.player.attack.sweep", 0.6, "campfire_cosy_smoke", 3)
			.cue(3, "entity.villager.no", 0.6);
		role("devilsadvocate").off("paper").cue(1, "entity.villager.no", 1.4).cue(2, "item.book.page_turn", 1.2).cue(3, "entity.villager.yes", 0.7);
		role("assassin").hand("netherite_sword").cue(1, "block.wool.step", 0.6).cue(2, "entity.player.attack.crit", 1, "crit", 10).cue(3, "item.trident.return", 1.4);
		role("mastermind").cue(1, "block.stone_button.click_on", 1.2).cue(2, "block.stone_button.click_on", 1.4)
			.cue(3, "entity.evoker.prepare_attack", 1.2, "enchant", 10);

		role("zombuul").cue(1, "entity.zombie.ambient", 0.7, bits("dirt"), 10).cue(2, "entity.zombie.ambient", 0.6).cue(3, "entity.zombie.infect", 0.7);
		role("pukka").cue(1, "entity.cat.hiss", 0.7).cue(2, "entity.cat.hiss", 0.8).cue(3, "entity.bee.sting", 0.7, dust(0.3, 0.8, 0.2), 10);
		role("shabaloth").hand("bone").cue(1, "entity.generic.eat", 0.7).cue(2, "entity.generic.eat", 0.6).cue(3, "entity.player.burp", 0.6, "item_slime", 8);
		role("po").cue(1, "block.note_block.pling", 1.8).cue(2, "entity.player.attack.sweep", 1, "sweep_attack", 1)
			.cue(3, "entity.player.attack.sweep", 0.8, "sweep_attack", 1);

		role("apprentice").hand("stick").off("book").cue(1, "entity.evoker.cast_spell", 1.4, "witch", 8).cue(2, "block.fire.extinguish", 1.5, "poof", 8)
			.cue(3, "entity.villager.no", 1.4);
		role("matron").cue(1, "entity.villager.no", 1).cue(2, "block.wooden_trapdoor.close", 1).cue(3, "block.wooden_trapdoor.close", 0.8);
		role("judge").hand("mace").cue(1, "entity.zombie.attack_wooden_door", 1.6).cue(2, "entity.villager.no", 0.7).cue(3, "block.wooden_trapdoor.open", 0.7);
		role("bishop").off("lightning_rod").cue(1, "block.amethyst_block.chime", 1, "end_rod", 5).cue(2, "block.amethyst_block.chime", 1.2, "end_rod", 5)
			.cue(3, "block.bell.use", 0.8);
		role("voudon").hand("arrow").off("armor_stand").cue(1, "entity.vex.hurt", 1).cue(2, "entity.vex.hurt", 1.2)
			.cue(3, "entity.witch.celebrate", 0.8, dust(0.6, 0.2, 0.8), 10);
	}

	private static void sectsAndViolets() {
		role("clockmaker").off("clock").cue(1, "block.stone_button.click_on", 1.6).cue(2, "block.stone_button.click_off", 1.6).cue(3, "block.note_block.bell", 1.2);
		role("dreamer").cue(1, "entity.fox.sleep", 1, "cloud", 4).cue(2, "entity.fox.sleep", 1.1).cue(3, "entity.villager.hurt", 1.7);
		role("snakecharmer").hand("bamboo").cue(1, "block.note_block.flute", 1.0, "note", 3).cue(2, "block.note_block.flute", 1.19, "note", 3)
			.cue(3, "block.note_block.flute", 0.84, "note", 3);
		role("mathematician").off("writable_book").cue(1, "ui.cartography_table.take_result", 1.4).cue(2, "entity.villager.ambient", 1.2)
			.cue(3, "entity.experience_orb.pickup", 1.2, "happy_villager", 6);
		role("flowergirl").off("pink_petals").cue(1, "block.pink_petals.place", 1.2, "cherry_leaves", 10).cue(2, "block.pink_petals.place", 1.4, "cherry_leaves", 10)
			.cue(3, "block.cherry_leaves.break", 1.3, "cherry_leaves", 16);
		role("towncrier").hand("bell").cue(1, "block.bell.use", 1.5).cue(2, "block.bell.use", 1.5).cue(3, "entity.villager.celebrate", 0.8);
		role("oracle").off("skeleton_skull").cue(1, "entity.skeleton.ambient", 0.7).cue(2, "block.amethyst_block.chime", 0.5, "soul", 5)
			.cue(3, "block.soul_sand.break", 0.7);
		role("savant").off("enchanted_book").cue(1, "block.note_block.pling", 0.9).cue(2, "block.note_block.pling", 1.3).cue(3, "entity.villager.ambient", 1);
		role("seamstress").hand("string").cue(1, "block.wool.place", 1.5).cue(2, "block.wool.place", 1.3).cue(3, "entity.villager.yes", 1.4);
		role("philosopher").cue(1, "entity.villager.ambient", 0.6).cue(2, "entity.experience_orb.pickup", 0.9, "end_rod", 4).cue(3, "entity.villager.ambient", 0.7);
		role("artist").hand("brush").off("painting").cue(1, "item.brush.brushing.generic", 1.2, dust(0.9, 0.2, 0.2), 5)
			.cue(2, "item.brush.brushing.generic", 1.4, dust(0.2, 0.4, 0.9), 5).cue(3, "entity.villager.yes", 1.2);
		role("juggler").hand("slime_ball").off("magma_cream").cue(1, "entity.snowball.throw", 1.2).cue(2, "entity.snowball.throw", 1.4)
			.cue(3, "entity.item.pickup", 1.2);
		role("sage").off("breeze_rod").cue(1, "entity.villager.ambient", 0.55).cue(2, "block.amethyst_block.chime", 0.7, "enchant", 8)
			.cue(3, "entity.villager.yes", 0.55);

		role("mutant").cue(1, "entity.slime.squish", 0.7, "item_slime", 5).cue(2, "entity.zombie_villager.ambient", 1.3)
			.cue(3, "entity.slime.squish", 0.6, "item_slime", 5);
		role("sweetheart").hand("peony").cue(1, "entity.cat.purr", 1.3, "heart", 4).cue(2, "entity.villager.celebrate", 1.5, "heart", 6)
			.cue(3, "block.note_block.harp", 1.5);
		role("barber").hand("shears").cue(1, "entity.sheep.shear", 1.5).cue(2, "entity.sheep.shear", 1.7).cue(3, "entity.villager.yes", 1.1);
		role("klutz").cue(1, "entity.player.small_fall", 1.2).cue(2, "entity.player.big_fall", 1, "poof", 8).cue(3, "entity.villager.ambient", 1.4);

		role("eviltwin").hand("glass_pane").cue(1, "block.glass.hit", 1.4).cue(2, "block.amethyst_block.chime", 1.6).cue(3, "block.glass.break", 1.3);
		role("witch").hand("stick").off("fermented_spider_eye").cue(1, "block.brewing_stand.brew", 0.9, "witch", 8).cue(2, "entity.witch.drink", 0.9, "witch", 8)
			.cue(3, "entity.witch.ambient", 1);
		role("cerenovus").hand("clock").cue(1, "block.note_block.hat", 1.0).cue(2, "block.note_block.hat", 1.0)
			.cue(3, "entity.illusioner.cast_spell", 1.2, "enchant", 12);
		role("pithag").hand("dead_bush").cue(1, "entity.witch.ambient", 0.7).cue(2, "entity.zombie_villager.converted", 1.4, "poof", 12)
			.cue(3, "entity.witch.celebrate", 0.6, "witch", 8);

		role("fanggu").cue(1, "entity.phantom.swoop", 1, "cloud", 6).cue(2, "entity.player.attack.sweep", 0.7, "sweep_attack", 1).cue(3, "entity.ravager.roar", 1.3);
		role("vigormortis").off("wither_rose").cue(1, "entity.wither_skeleton.ambient", 0.7, "soul", 6).cue(2, "block.soul_sand.break", 0.6, "soul", 8)
			.cue(3, "entity.evoker.prepare_summon", 0.7, "soul", 10);
		role("nodashii").cue(1, "entity.squid.squirt", 0.7, "squid_ink", 6).cue(2, "entity.glow_squid.ambient", 0.6)
			.cue(3, "entity.guardian.attack", 0.8, "squid_ink", 8);
		role("vortox").cue(1, "entity.enderman.teleport", 1.4, "reverse_portal", 12).cue(2, "entity.enderman.teleport", 0.7, "reverse_portal", 12)
			.cue(3, "entity.enderman.teleport", 1.8, "reverse_portal", 12);

		role("barista").hand("glass_bottle").cue(1, "item.bottle.fill", 1.3).cue(2, "block.fire.extinguish", 1.8, "cloud", 4).cue(3, "block.note_block.bell", 1.6);
		role("harlot").hand("feather").cue(1, "entity.cat.purr", 1.6).cue(2, "entity.villager.yes", 1.7, "heart", 3).cue(3, "block.note_block.harp", 1.2);
		role("butcher").hand("iron_axe").off("beef").cue(1, "entity.player.attack.strong", 0.8, dust(0.7, 0.05, 0.05), 6)
			.cue(2, "entity.player.attack.strong", 0.7, dust(0.7, 0.05, 0.05), 6).cue(3, "entity.villager.work_butcher", 1);
		role("bonecollector").hand("bone").off("bundle").cue(1, "entity.skeleton.step", 0.8).cue(2, "entity.skeleton.ambient", 1.2).cue(3, "item.bundle.insert", 0.8);
		role("deviant").cue(1, "entity.villager.no", 1.9).cue(2, "block.note_block.banjo", 1.0, "note", 3).cue(3, "block.note_block.banjo", 1.33, "note", 3);
	}

	private static void carouselTownsfolk() {
		role("steward").hand("trial_key").cue(1, "block.chain.step", 1.6).cue(2, "block.wooden_door.open", 0.9).cue(3, "entity.villager.yes", 0.9);
		role("knight").hand("diamond_sword").hat("chainmail_helmet").cue(1, "item.armor.equip_chain", 1).cue(2, "item.armor.equip_iron", 0.8)
			.cue(3, "item.shield.block", 1.2);
		role("noble").cue(1, "block.stone_button.click_on", 1.8).cue(2, "entity.villager.no", 0.8).cue(3, "block.wooden_button.click_on", 0.7);
		role("shugenja").hand("compass").cue(1, "block.note_block.chime", 0.8).cue(2, "block.note_block.chime", 1.0)
			.cue(3, "item.lodestone_compass.lock", 1.2, "end_rod", 5);
		role("pixie").cue(1, "entity.allay.ambient_without_item", 1.6, "end_rod", 6).cue(2, "block.amethyst_block.chime", 2.0, "firework", 6)
			.cue(3, "block.amethyst_block.chime", 1.7, "glow", 6);
		role("bountyhunter").hand("lead").off("filled_map").cue(1, "item.lead.untied", 0.8).cue(2, "entity.fishing_bobber.throw", 0.7).cue(3, "item.lead.tied", 0.8);
		role("highpriestess").hand("nether_star").cue(1, "block.beacon.power_select", 1.3, "end_rod", 10).cue(2, "block.amethyst_block.resonate", 1)
			.cue(3, "block.amethyst_block.chime", 0.9, "glow", 6);
		role("balloonist").hand("lead").cue(1, "entity.puffer_fish.blow_up", 1.2).cue(2, "block.wool.place", 1.6, "cloud", 6).cue(3, "entity.villager.celebrate", 1.2);
		role("general").hand("golden_sword").cue(1, "block.note_block.snare", 1).cue(2, "entity.player.attack.sweep", 0.9).cue(3, "item.armor.equip_gold", 0.9);
		role("preacher").off("book").cue(1, "entity.villager.ambient", 0.7).cue(2, "block.wood.hit", 0.7).cue(3, "entity.villager.celebrate", 0.7);
		role("villageidiot").cue(1, "entity.villager.ambient", 1.5).cue(2, "entity.chicken.ambient", 1.2)
			.cue(3, "entity.villager.celebrate", 1.4, "happy_villager", 6);
		role("king").hand("golden_shovel").hat("golden_helmet").cue(1, "block.bell.use", 0.7, "wax_on", 8).cue(2, "item.armor.equip_gold", 1)
			.cue(3, "entity.villager.yes", 0.6);
		role("cultleader").off("black_candle").cue(1, "entity.evoker.prepare_wololo", 1, "enchant", 12).cue(2, "entity.evoker.prepare_wololo", 0.8)
			.cue(3, "entity.evoker.cast_spell", 0.7, "enchant", 12);
		role("acrobat").cue(1, "block.wool.step", 1.4).cue(2, "block.wool.step", 1.6).cue(3, "entity.villager.celebrate", 1.3, "firework", 6);
		role("lycanthrope").cue(1, "entity.wolf_angry.growl", 0.8).cue(2, "entity.wolf.ambient", 0.5).cue(3, "entity.wolf_big.growl", 0.6);
		role("alsaahir").cue(1, "entity.illusioner.cast_spell", 1.2, "witch", 5).cue(2, "entity.illusioner.cast_spell", 1.4, "witch", 5)
			.cue(3, "entity.illusioner.cast_spell", 1.6, "crit", 8);
		role("engineer").hand("lever").off("map").cue(1, "item.book.page_turn", 0.9).cue(2, "block.piston.extend", 1.2)
			.cue(3, "block.piston.contract", 1.2, "electric_spark", 8);
		role("nightwatchman").hand("lantern").cue(1, "block.lantern.place", 1).cue(2, "entity.villager.ambient", 0.7).cue(3, "block.bell.use", 1.1);
		role("huntsman").off("bow").cue(1, "item.crossbow.loading_middle", 0.8).cue(2, "entity.arrow.shoot", 1, "crit", 6).cue(3, "entity.arrow.hit", 1);
		role("princess").cue(1, "block.amethyst_block.chime", 1.8, "end_rod", 4).cue(2, "entity.villager.celebrate", 1.8).cue(3, "block.amethyst_block.chime", 1.5);
		role("fisherman").hand("fishing_rod").off("cod").cue(1, "entity.fishing_bobber.throw", 1).cue(2, "entity.fishing_bobber.splash", 1, "splash", 10)
			.cue(3, "entity.fishing_bobber.retrieve", 1, "fishing", 6);
		role("alchemist").hand(potion(200, 60, 200)).off("gold_ingot").cue(1, "item.bottle.empty", 1.2).cue(2, "block.brewing_stand.brew", 1.1, "witch", 6)
			.cue(3, "block.amethyst_block.chime", 1.3, "wax_on", 10);
		role("cannibal").hand("cooked_beef").cue(1, "entity.generic.eat", 0.9).cue(2, "entity.generic.eat", 0.8).cue(3, "entity.player.burp", 0.8);
		role("amnesiac").cue(1, "entity.villager.ambient", 1.3).cue(2, "entity.villager.ambient", 1.1).cue(3, "entity.villager.no", 1.3);
		role("farmer").hand("iron_hoe").off("wheat_seeds").cue(1, "item.hoe.till", 1, bits("farmland"), 8).cue(2, "item.hoe.till", 0.9, bits("farmland"), 8)
			.cue(3, "item.crop.plant", 1, "composter", 8);
		role("choirboy").hand("paper").cue(1, "block.note_block.bell", 1.0, "note", 3).cue(2, "block.note_block.bell", 1.26, "note", 3)
			.cue(3, "block.note_block.bell", 1.5, "note", 4);
		role("banshee").cue(1, "entity.ghast.scream", 1.3, "soul", 8).cue(2, "entity.phantom.ambient", 1.2).cue(3, "entity.vex.charge", 0.7, "sculk_soul", 8);
		role("magician").hand("end_rod").off("cauldron").cue(1, "entity.evoker.cast_spell", 1.5, "enchant", 8).cue(2, "block.note_block.pling", 1.6)
			.cue(3, "entity.rabbit.ambient", 1.2, "poof", 12);
		role("poppygrower").hand("poppy").off("bone_meal").cue(1, "block.grass.place", 1).cue(2, "item.bone_meal.use", 1, "happy_villager", 8)
			.cue(3, "entity.player.breath", 1.3);
		role("atheist").cue(1, "entity.villager.no", 0.9).cue(2, "entity.villager.no", 1.1).cue(3, "block.wooden_button.click_off", 0.8);
	}

	private static void carouselOutsiders() {
		role("hermit").off("lantern").cue(1, "block.lantern.place", 0.8).cue(2, "entity.villager.no", 0.7).cue(3, "block.wooden_door.close", 0.8);
		role("ogre").cue(1, "entity.hoglin.angry", 0.7).cue(2, "entity.ravager.step", 0.7, "dust_plume", 6).cue(3, "entity.ravager.roar", 0.9);
		role("golem").cue(1, "entity.iron_golem.step", 0.8).cue(2, "entity.iron_golem.repair", 0.8).cue(3, "entity.iron_golem.attack", 0.8, "dust_plume", 8);
		role("plaguedoctor").hand("soul_lantern").cue(1, "block.campfire.crackle", 1, "campfire_cosy_smoke", 3)
			.cue(2, "block.campfire.crackle", 0.8, "campfire_cosy_smoke", 3).cue(3, "entity.villager.ambient", 0.6);
		role("politician").cue(1, "entity.villager.trade", 1).cue(2, "entity.villager.celebrate", 1, "happy_villager", 6).cue(3, "entity.villager.yes", 0.8);
		role("zealot").cue(1, "entity.villager.yes", 1.0).cue(2, "entity.villager.yes", 1.2).cue(3, "entity.villager.yes", 1.5, "angry_villager", 3);
		role("damsel").cue(1, "entity.villager.ambient", 1.8).cue(2, "entity.player.breath", 1.6).cue(3, "entity.villager.hurt", 1.7);
		role("snitch").cue(1, "entity.fox.sniff", 1.4).cue(2, "entity.villager.yes", 1.5).cue(3, "entity.villager.ambient", 1.6);
		role("heretic").cue(1, "block.bell.use", 0.55).cue(2, "entity.witch.ambient", 1.2).cue(3, "entity.villager.no", 1.0);
		role("puzzlemaster").hand("jigsaw").cue(1, "block.stone_button.click_on", 1.4).cue(2, "block.stone_button.click_on", 1.2)
			.cue(3, "block.note_block.pling", 1.8, "happy_villager", 6);
		role("hatter").hand("flower_pot").cue(1, "entity.villager.celebrate", 1.2).cue(2, "item.bottle.empty", 1.4, "splash", 6)
			.cue(3, "entity.enderman.teleport", 1.5, "portal", 10);
	}

	private static void carouselMinions() {
		role("mezepheles").hand("feather").off("paper").cue(1, "ui.cartography_table.take_result", 1).cue(2, "item.book.page_turn", 0.8, "enchant", 8)
			.cue(3, "entity.villager.trade", 0.7);
		role("harpy").cue(1, "entity.phantom.flap", 1.2).cue(2, "entity.parrot.hurt", 0.7).cue(3, "entity.phantom.bite", 1, "sweep_attack", 1);
		role("fearmonger").hand("jack_o_lantern").cue(1, "entity.enderman.stare", 1.2).cue(2, "entity.ghast.warn", 1.2).cue(3, "entity.witch.ambient", 0.7);
		role("psychopath").hand("stone_sword").cue(1, "entity.player.attack.crit", 1.2, "crit", 6).cue(2, "entity.player.attack.crit", 1.3, "crit", 6)
			.cue(3, "entity.vindicator.celebrate", 1.2, "crit", 6);
		role("wizard").hand("blaze_rod").cue(1, "entity.evoker.prepare_attack", 1, "witch", 8).cue(2, "block.end_portal_frame.fill", 0.8, "enchanted_hit", 14)
			.cue(3, "entity.villager.ambient", 0.5);
		role("widow").hand("wither_rose").cue(1, "entity.villager.hurt", 0.7).cue(2, "entity.spider.ambient", 1.2).cue(3, "block.wool.place", 0.6, "squid_ink", 4);
		role("xaan").hand("dragon_breath").cue(1, "block.note_block.hat", 1.4).cue(2, "entity.lingering_potion.throw", 0.8, "witch", 14)
			.cue(3, "block.brewing_stand.brew", 0.6, "witch", 14);
		role("marionette").cue(1, "block.bamboo.hit", 1.2).cue(2, "block.bamboo.hit", 1.0).cue(3, "block.bamboo.break", 0.8);
		role("wraith").cue(1, "entity.ghast.ambient", 1.6, "white_smoke", 8).cue(2, "entity.phantom.ambient", 0.7).cue(3, "entity.ghast.ambient", 1.3, "white_smoke", 8);
		role("summoner").hand("red_candle").cue(1, "block.respawn_anchor.charge", 0.8, "small_flame", 8).cue(2, "block.respawn_anchor.set_spawn", 0.8, "flame", 14)
			.cue(3, "entity.blaze.shoot", 0.7, "lava", 6);
		role("goblin").cue(1, "entity.piglin.jealous", 1.3).cue(2, "entity.piglin.celebrate", 1.3).cue(3, "entity.piglin.ambient", 1.4);
		role("boomdandy").hand("tnt").off("flint_and_steel").cue(1, "item.flintandsteel.use", 1).cue(2, "entity.tnt.primed", 1.2, "smoke", 6)
			.cue(3, "entity.generic.explode", 0.9, "explosion", 1);
		role("vizier").cue(1, "block.wooden_button.click_on", 0.6).cue(2, "entity.villager.no", 0.6).cue(3, "entity.villager.ambient", 0.6);
		role("organgrinder").off("jukebox").cue(1, "block.note_block.bit", 1.0, "note", 3).cue(2, "block.note_block.bit", 1.26, "note", 3)
			.cue(3, "block.note_block.bit", 1.5, "note", 3);
		role("boffin").hand("redstone_torch").off("repeater").cue(1, "block.comparator.click", 1.2).cue(2, "block.redstone_torch.burnout", 1, "smoke", 6)
			.cue(3, "entity.bee.sting", 1.4, "electric_spark", 10);
	}

	private static void carouselDemons() {
		role("yaggababble").cue(1, "entity.villager.ambient", 1.9).cue(2, "entity.villager.ambient", 0.6).cue(3, "block.fire.extinguish", 1.8);
		role("lilmonsta").hand("dragon_egg").cue(1, "entity.ghastling.ambient", 1.2).cue(2, "entity.fox.bite", 1.2).cue(3, "entity.ghastling.ambient", 0.7, "soul_fire_flame", 8);
		role("ojo").hand("ender_eye").cue(1, "entity.ender_eye.launch", 1).cue(2, "entity.ender_eye.death", 0.8, "portal", 10)
			.cue(3, "block.end_portal_frame.fill", 0.6);
		role("kazali").cue(1, "entity.illusioner.prepare_blindness", 0.8).cue(2, "entity.vex.charge", 0.8, "trial_omen", 8)
			.cue(3, "entity.evoker.celebrate", 0.7, "ominous_spawning", 8);
		role("legion").cue(1, "entity.husk.ambient", 0.8).cue(2, "entity.drowned.ambient", 0.8).cue(3, "entity.zombie_villager.ambient", 0.7, "ash", 12);
		role("lordoftyphon").hand("conduit").cue(1, "ambient.underwater.enter", 0.7, "rain", 12).cue(2, "entity.elder_guardian.curse", 1, "splash", 14)
			.cue(3, "item.trident.thunder", 1.2, "nautilus", 10);
		role("lleech").cue(1, "entity.slime.attack", 0.7).cue(2, "entity.generic.drink", 0.6, "damage_indicator", 4).cue(3, "entity.player.burp", 0.6);
		role("alhadikhia").off("wither_skeleton_skull").cue(1, "block.chest.locked", 1).cue(2, "block.chest.locked", 0.9).cue(3, "block.chest.locked", 0.8, "soul", 8);
		role("riot").hand("torch").cue(1, "entity.pillager.celebrate", 1, "lava", 4).cue(2, "entity.pillager.ambient", 0.8, "angry_villager", 4)
			.cue(3, "entity.ravager.roar", 1.2, "lava", 4);
		role("leviathan").cue(1, "entity.elder_guardian.ambient", 0.8, "splash", 12).cue(2, "entity.elder_guardian.hurt", 0.7, "splash", 12)
			.cue(3, "entity.dolphin.splash", 0.6, "bubble_pop", 10);
	}

	private static void carouselTravellers() {
		role("cacklejack").cue(1, "entity.slime.jump", 1.2).cue(2, "entity.witch.celebrate", 1.7).cue(3, "entity.slime.jump", 1.0);
		role("gangster").hand("stick").cue(1, "block.wood.hit", 0.8).cue(2, "block.wood.hit", 0.8).cue(3, "entity.villager.no", 0.55);
		role("gnome").hat("red_mushroom").cue(1, "entity.villager.no", 1.7).cue(2, "entity.player.attack.knockback", 1.3).cue(3, "block.stone.place", 1.2);
	}

	/** Whether a character has an emote of its own. */
	static boolean has(String roleId) {
		return BY_ROLE.containsKey(roleId);
	}

	/** Every character with an emote of its own. */
	static Set<String> roles() {
		return Collections.unmodifiableSet(BY_ROLE.keySet());
	}

	/** The types that have an emote for anyone without their own. */
	static Set<String> types() {
		return Collections.unmodifiableSet(BY_TYPE.keySet());
	}

	/** A character's emote: its own, or its type's. */
	static Emote of(String roleId, String type) {
		Emote own = BY_ROLE.get(roleId);
		return own != null ? own : BY_TYPE.getOrDefault(type, BY_TYPE.get("townsfolk"));
	}

	/** Every emote there is: the characters' own, and the types'. */
	static List<Emote> all() {
		List<Emote> all = new ArrayList<>(BY_ROLE.values());
		all.addAll(BY_TYPE.values());
		return all;
	}
}
