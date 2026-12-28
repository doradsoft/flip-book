import type { CommandContext } from "./types";

/** A missing adapter gate means navigation is ready, preserving the default command behavior. */
export function navigationInputReady(ctx: CommandContext): boolean {
	return ctx.handle?.isNavigationInputReady?.() !== false;
}
