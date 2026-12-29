package dev.clocktower.core.ability;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.TokenEffect;
import dev.clocktower.core.TokenWords;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What the words on a reminder token tell the mod, over the tokens of every official character. */
class TokenWordsTest {
	/** A character's reminder token. */
	private record Token(String source, String words) {
		private TokenEffect effect() {
			return TokenWords.effect(words, source);
		}
	}

	/** Every official character's reminder tokens. */
	private static List<Token> official() {
		return Table.PACK.all().stream().flatMap(r -> Stream.concat(r.reminders().stream(), r.globalReminders().stream())
			.map(words -> new Token(r.id(), words))).distinct().toList();
	}

	@Test
	void theOfficialTokensThatDoSomething() {
		assertEquals(Map.ofEntries(entry("Poisoned", TokenEffect.POISONED), entry("Drunk", TokenEffect.DRUNK), entry("Is The Drunk", TokenEffect.DRUNK),
			entry("Drunk 3", TokenEffect.DRUNK), entry("Drunk 2", TokenEffect.DRUNK), entry("Drunk 1", TokenEffect.DRUNK),
			entry("Safe", TokenEffect.PROTECTED), entry("Everyone Is Drunk", TokenEffect.OTHERS_DRUNK), entry("Is The Marionette", TokenEffect.MARIONETTE),
			entry("No Ability", TokenEffect.NO_ABILITY), entry("Has Ability", TokenEffect.KEEPS_ABILITY)),
			official().stream().filter(token -> token.effect() != TokenEffect.NONE)
				.collect(Collectors.toMap(Token::words, Token::effect, (one, same) -> {
					assertEquals(one, same);
					return one;
				})));
	}

	/** The Preacher's says what was done to somebody; everyone else's, that their own ability is used up. The Pixie has another's. */
	@Test
	void whoseAbilityItIs() {
		assertEquals(List.of("preacher"), official().stream().filter(token -> token.effect() == TokenEffect.NO_ABILITY).map(Token::source).toList());
		assertEquals(Set.of("vigormortis", "bonecollector", "banshee"),
			official().stream().filter(token -> token.effect() == TokenEffect.KEEPS_ABILITY).map(Token::source).collect(Collectors.toSet()));
		assertEquals(TokenEffect.NONE, TokenWords.effect("No Ability", "slayer"));
		assertEquals(TokenEffect.NONE, TokenWords.effect("Has Ability", "pixie"));
	}

	/** (Lil' Monsta has another, for whoever dies.) */
	@Test
	void oneOfficialTokenMakesWhoeverHasItTheDemon() {
		assertEquals(List.of("lilmonsta: Is The Demon"),
			Table.PACK.all().stream().flatMap(role -> role.demonToken().map(words -> role.id() + ": " + words).stream()).toList());
		assertFalse(Table.role("lilmonsta").marksTheDemon("Dead"));
	}

	/** (The one official token with that word, the Angel's, stops no death. A server's own characters may have one that does.) */
	@Test
	void protectedStopsTheDemonUnlessItIsTheAngels() {
		assertEquals(List.of("angel"), official().stream().filter(token -> token.words().equals("Protected")).map(Token::source).toList());
		assertEquals(TokenEffect.NONE, TokenWords.effect("Protected", "angel"));
		assertEquals(TokenEffect.PROTECTED, TokenWords.effect("Protected", "monk"));
		assertEquals(TokenEffect.PROTECTED, TokenWords.effect("Protected", ""));
	}

	@Test
	void onlyTheWholeWordsCountInAnyCase() {
		assertEquals(TokenEffect.POISONED, TokenWords.effect("POISONED", ""));
		assertEquals(TokenEffect.DRUNK, TokenWords.effect("drunk 2", ""));
		for (String note : List.of("Drunk 4", "Poisoned?", "Not poisoned", "Poison", "Protect", "")) {
			assertEquals(TokenEffect.NONE, TokenWords.effect(note, ""), note);
		}
	}

	/** (In Turkish a capital I is written small without its dot, so "Is" would be another word.) */
	@Test
	void theWordsAreTheSameWhateverLanguageTheComputerIsSetTo() {
		Locale usual = Locale.getDefault();
		Locale.setDefault(Locale.of("tr"));
		try {
			assertEquals(TokenEffect.OTHERS_DRUNK, TokenWords.effect("Everyone Is Drunk", ""));
		} finally {
			Locale.setDefault(usual);
		}
	}

	/**
	 * Put down by hand, a token does what it does when the Storyteller applies an ability's suggestion: every token the
	 * characters of the base editions suggest, and the one of a server's own character that protects.
	 */
	@Test
	void theTokensAbilitiesSuggestDoTheSameByHand() {
		Table tb = Table.of("monk", "poisoner", "drunk", "imp", "butler").start();
		tb.night(2, 4);
		tb.night(5, 1);
		tb.next().next().night(1, 5);

		Table snv = Table.of("philosopher", "eviltwin", "sweetheart", "nodashii", "dreamer", "witch", "cerenovus").start();
		snv.runner().resolveNight(1, List.of(), List.of(Table.role("dreamer")), false);
		snv.night(2, 5);
		snv.night(6, 5);
		snv.runner().resolveNight(7, List.of(5), List.of(Table.role("oracle")), false);
		snv.game().kill(3, DeathCause.NIGHT_KILL);
		snv.night(3, 5);

		Table bmr = Table.of("sailor", "innkeeper", "courtier", "minstrel", "fool", "devilsadvocate", "pukka", "grandmother", "exorcist").start();
		bmr.night(1, 2);
		bmr.runner().resolveNight(3, List.of(), List.of(Table.role("fool")), false);
		bmr.night(6, 5);
		bmr.night(7, 5);
		bmr.next().game().execute(5, false);
		bmr.next().night(1, 1);
		bmr.night(2, 3, 4);
		bmr.night(9, 7);
		bmr.next().game().execute(6, true);

		Table own = Table.of("monk=protect", "poisoner", "fool", "imp", "empath").toNightTwo();
		own.night(1, 5);
		own.night(4, 3);

		Set<String> met = new TreeSet<>();
		for (Table game : List.of(tb, snv, bmr, own)) {
			for (Suggestion suggestion : game.runner().pendingSuggestions()) {
				if (suggestion.effect() instanceof Suggestion.PlaceToken token) {
					String whose = token.sourceRoleId() + ": " + token.label();
					met.add(whose);
					assertEquals(token.tokenEffect(), TokenWords.effect(token.label(), token.sourceRoleId()), whose);
				}
			}
		}
		assertEquals(Set.of("monk: Safe", "poisoner: Poisoned", "drunk: Drunk", "butler: Master",
			"philosopher: Is The Philosopher", "philosopher: Drunk", "eviltwin: Twin", "sweetheart: Drunk", "nodashii: Poisoned",
			"witch: Cursed", "cerenovus: Mad", "sailor: Drunk", "innkeeper: Safe", "innkeeper: Drunk", "courtier: Drunk",
			"minstrel: Everyone Is Drunk", "fool: No Ability", "devilsadvocate: Survives Execution", "pukka: Poisoned",
			"grandmother: Grandchild", "exorcist: Chosen", "monk: Protected"), met);
	}

	@Test
	void theOfficialTokensThatSaySomeoneDied() {
		assertEquals(Set.of("Dead"),
			official().stream().map(Token::words).filter(TokenWords::sayDeath).collect(Collectors.toSet()));
	}

	@Test
	void aDeathIsAWholeWordInAnyCase() {
		for (String death : List.of("DEAD", "killed by the Demon", "Dies at dawn", "A quiet death")) {
			assertTrue(TokenWords.sayDeath(death), death);
		}
		for (String none : List.of("Deadly", "Skilled", "About To Die", "Cannot Die", "DIED TODAY", "")) {
			assertFalse(TokenWords.sayDeath(none), none);
		}
	}
}
