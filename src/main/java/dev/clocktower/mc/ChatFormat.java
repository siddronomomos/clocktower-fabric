package dev.clocktower.mc;

import dev.clocktower.server.Line;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Turns controller lines into chat components in vanilla chat colours. */
final class ChatFormat {
	private ChatFormat() {
	}

	static Component toComponent(Line line) {
		MutableComponent prefix = switch (line.kind()) {
			case PUBLIC -> Component.literal("[Clocktower] ").withStyle(ChatFormatting.DARK_AQUA);
			case PRIVATE, CARD -> Component.literal("[Only you] ").withStyle(ChatFormatting.DARK_PURPLE);
			case STORYTELLER -> Component.literal("[Storyteller] ").withStyle(ChatFormatting.DARK_GRAY);
			case WARNING -> Component.literal("[Warning] ").withStyle(ChatFormatting.GOLD);
			default -> Component.empty();
		};
		MutableComponent body = switch (line.kind()) {
			case PUBLIC -> Component.literal(line.text()).withStyle(ChatFormatting.YELLOW);
			case PRIVATE -> Component.literal(line.text()).withStyle(ChatFormatting.LIGHT_PURPLE);
			case CARD -> Component.literal(line.text() + (line.detail() == null || line.detail().isEmpty() ? "" : ": " + line.detail()))
				.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
			case STORYTELLER -> Component.literal(line.text()).withStyle(ChatFormatting.GRAY);
			case WARNING -> Component.literal(line.text()).withStyle(ChatFormatting.YELLOW);
			case FEEDBACK -> Component.literal(line.text()).withStyle(ChatFormatting.WHITE);
			case ERROR -> Component.literal(line.text()).withStyle(ChatFormatting.RED);
			case HEADER -> Component.literal("— " + line.text() + " —").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
		};
		if (line.clickCommand() != null) {
			ClickEvent click = line.suggest()
				? new ClickEvent.SuggestCommand(line.clickCommand())
				: new ClickEvent.RunCommand(line.clickCommand());
			body = body.withStyle(style -> {
				var styled = style.withClickEvent(click).withUnderlined(true).withColor(ChatFormatting.AQUA);
				return line.hover() == null ? styled : styled.withHoverEvent(new HoverEvent.ShowText(Component.literal(line.hover())));
			});
		}
		MutableComponent out = prefix.append(body);
		// Buttons after the text, each with a command of its own: "[TP] [Message]".
		for (Line.Button button : line.buttons()) {
			out.append(Component.literal(" "));
			out.append(Component.literal(button.label()).withStyle(style -> {
				var styled = style.withClickEvent(new ClickEvent.RunCommand(button.command())).withColor(ChatFormatting.AQUA);
				return button.hover() == null ? styled : styled.withHoverEvent(new HoverEvent.ShowText(Component.literal(button.hover())));
			}));
		}
		return out;
	}
}
