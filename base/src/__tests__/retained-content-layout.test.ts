import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { FlipBook } from "../flipbook";
import { createMockContainer, getFlipBookInternals } from "./test-utils";

type DomElement = HTMLElement;

vi.mock("hammerjs", () => {
	function MockHammer() {
		return { on: vi.fn(), off: vi.fn(), destroy: vi.fn(), get: () => ({ set: vi.fn() }) };
	}
	MockHammer.DIRECTION_HORIZONTAL = 6;
	MockHammer.DIRECTION_ALL = 30;
	return { default: MockHammer };
});

describe("retained content layout", () => {
	let container: HTMLDivElement;
	let pages: HTMLDivElement[];
	let book: FlipBook | undefined;
	let callbacks: Map<number, FrameRequestCallback>;
	let nextFrame: number;
	let idleCallbacks: Map<number, IdleRequestCallback>;
	let nextIdle: number;

	beforeEach(() => {
		({ container, pages } = createMockContainer(24));
		for (const page of pages) {
			page.innerHTML =
				'<div class="flipbook-page-scrollport"><div class="flipbook-page-content"><button>Original chapter</button></div></div>';
		}
		callbacks = new Map();
		nextFrame = 0;
		idleCallbacks = new Map();
		nextIdle = 0;
		vi.spyOn(window, "requestAnimationFrame").mockImplementation((callback) => {
			callbacks.set(++nextFrame, callback);
			return nextFrame;
		});
		vi.spyOn(window, "cancelAnimationFrame").mockImplementation((id) => {
			callbacks.delete(id);
		});
		vi.stubGlobal("requestIdleCallback", undefined);
		vi.stubGlobal("cancelIdleCallback", undefined);
	});

	afterEach(() => {
		book?.destroy();
		book = undefined;
		container.remove();
		vi.restoreAllMocks();
		vi.unstubAllGlobals();
	});

	function open(leavesBuffer: number | undefined = 0) {
		book = new FlipBook({
			pagesCount: pages.length,
			initialTurnedLeaves: [0, 1, 2, 3, 4, 5, 6],
			leavesBuffer,
			keepPageContentLayout: true,
			coverPageIndices: "auto",
			enableHistory: false,
		});
		book.render(container);
		return book;
	}

	function openWithRunway(leavesBuffer: number | undefined = 0) {
		book = new FlipBook({
			pagesCount: pages.length,
			initialTurnedLeaves: [0, 1, 2, 3, 4, 5, 6],
			leavesBuffer,
			keepPageContentLayout: true,
			preparedTurnRunwayLeaves: 4,
			coverPageIndices: "auto",
			enableHistory: false,
		});
		book.render(container);
		return book;
	}

	function scrollportElement(index: number) {
		return pages[index].firstElementChild as DomElement;
	}

	function frame() {
		const current = Array.from(callbacks.values());
		callbacks.clear();
		for (const callback of current) callback(performance.now());
	}

	function finishPreparation() {
		for (let index = 0; callbacks.size && index < pages.length; index++) frame();
		expect(callbacks.size).toBe(0);
	}

	function useIdlePreparation() {
		vi.stubGlobal("requestIdleCallback", function (this: unknown, callback: IdleRequestCallback) {
			expect(this).toBe(window);
			idleCallbacks.set(++nextIdle, callback);
			return nextIdle;
		});
		vi.stubGlobal("cancelIdleCallback", function (this: unknown, handle: number) {
			expect(this).toBe(window);
			idleCallbacks.delete(handle);
		});
	}

	function idle() {
		const current = Array.from(idleCallbacks.values());
		idleCallbacks.clear();
		for (const callback of current) {
			callback({ didTimeout: false, timeRemaining: () => 10 });
		}
	}

	function finishIdlePreparation() {
		for (
			let index = 0;
			(callbacks.size || idleCallbacks.size) && index < pages.length * 2;
			index++
		) {
			if (callbacks.size) frame();
			if (idleCallbacks.size) idle();
		}
		expect(callbacks.size).toBe(0);
		expect(idleCallbacks.size).toBe(0);
	}

	it("warms boundary paper before reporting navigation preparation", () => {
		const reader = openWithRunway(undefined);
		const ready = vi.fn();
		reader.onPageContentPrepared(ready);
		expect(pages[14].style.willChange).toBe("transform, clip-path");
		expect(pages[14].classList.contains("page--flipping")).toBe(true);
		expect(pages[14].style.clipPath).toBe("");
		expect(ready).not.toHaveBeenCalled();
		frame();
		expect(pages[14].style.clipPath).toBe("");
		expect(ready).not.toHaveBeenCalled();
		frame();
		expect(pages[14].style.clipPath).toContain("polygon");
		expect(pages[12].style.clipPath).toContain("polygon");
		expect(ready).not.toHaveBeenCalled();
		frame();
		expect(pages[14].style.clipPath).toBe("");
		expect(pages[14].style.willChange).toBe("transform, clip-path");
		expect(ready).not.toHaveBeenCalled();
		frame();
		expect(pages[14].style.willChange).toBe("");
		expect(pages[14].classList.contains("page--flipping")).toBe(false);
		expect(pages[12].style.clipPath).toBe("");
		expect(ready).toHaveBeenCalledOnce();
	});

	it("restores the current leaf position when navigation changes during warm-up", () => {
		const reader = openWithRunway(undefined);
		reader.jumpToPage(23);
		const turnedTransform = pages[14].style.transform;
		for (let index = 0; index < 4; index++) frame();
		expect(pages[14].style.transform).toBe(turnedTransform);
		expect(pages[14].style.clipPath).toBe("");
		expect(pages[14].style.willChange).toBe("");
	});

	it("restores boundary paper when destroyed during renderer warm-up", () => {
		const reader = openWithRunway(undefined);
		frame();
		frame();
		expect(pages[14].style.clipPath).toContain("polygon");
		reader.destroy();
		expect(pages[14].style.clipPath).toBe("");
		expect(pages[14].style.willChange).toBe("");
		expect(pages[14].classList.contains("page--flipping")).toBe(false);
		book = undefined;
	});

	it("retains nearby text layout without exposing covered content to input or accessibility", () => {
		open();
		for (const index of [13, 14]) {
			expect(scrollportElement(index).style.contentVisibility).toBe("visible");
			expect(scrollportElement(index).hasAttribute("inert")).toBe(false);
			expect(scrollportElement(index).getAttribute("aria-hidden")).toBeNull();
		}
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(scrollportElement(16).classList.contains("flipbook-layout-dormant")).toBe(true);
		expect(scrollportElement(16).hasAttribute("inert")).toBe(true);
		expect(scrollportElement(16).getAttribute("aria-hidden")).toBe("true");
		expect(pages[18].style.display).not.toBe("none");
		expect(pages[18].classList.contains("flipbook-layout-dormant")).toBe(true);
	});

	it.each([0, 1])("retains the adapter's mounted chapter through a turn (buffer=%s)", (buffer) => {
		const reader = open(buffer);
		const original = scrollportElement(10).firstChild;
		expect(scrollportElement(10).style.contentVisibility).toBe("visible");
		reader.jumpToPage(17);
		expect(pages[10].isConnected).toBe(true);
		expect(scrollportElement(10).firstChild).toBe(original);
		// React still mounts this chapter around the new first visible page.
		// Discarding its layout here makes the next turn rebuild a whole chapter.
		expect(scrollportElement(10).style.contentVisibility).toBe("visible");
		expect(pages[10].style.display).not.toBe("none");
		expect(scrollportElement(10).hasAttribute("inert")).toBe(true);
		expect(scrollportElement(10).getAttribute("aria-hidden")).toBe("true");
		expect(scrollportElement(2).style.contentVisibility).toBe("hidden");
		finishPreparation();
		expect(scrollportElement(20).style.contentVisibility).toBe("visible");
		reader.jumpToPage(23);
		expect(scrollportElement(10).style.contentVisibility).toBe("hidden");
		finishPreparation();
	});

	it("does not mutate unrelated page appearance when refreshing a current chapter", () => {
		const reader = open();
		const observer = new MutationObserver(() => {});
		observer.observe(container, { attributes: true, subtree: true });
		reader.refreshPageContent([13]);
		expect(
			observer.takeRecords().filter((record) => record.target !== scrollportElement(13)),
		).toHaveLength(0);
		reader.refreshPageContent([16]);
		expect(observer.takeRecords().some((record) => record.target === scrollportElement(16))).toBe(
			true,
		);
		observer.disconnect();
	});

	it("prepares newly materialized covered chapters separately after the critical pose", () => {
		const reader = open();
		reader.refreshPageContent([16, 18]);
		for (const index of [13, 14])
			expect(scrollportElement(index).style.contentVisibility).toBe("visible");
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
		frame();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
		frame();
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).hasAttribute("inert")).toBe(true);
	});

	it("promotes a newly required face immediately ahead of queued preparation", () => {
		const reader = open();
		reader.refreshPageContent([16, 18]);
		reader.jumpToPage(17);
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).hasAttribute("inert")).toBe(false);
		expect(scrollportElement(18).getAttribute("aria-hidden")).toBeNull();
	});

	it("does not prepare stale content after navigation reverses", () => {
		const reader = open();
		reader.refreshPageContent([16, 18]);
		reader.jumpToPage(1);
		finishPreparation();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
	});

	it.each(["pointerup", "pointercancel", "blur"])(
		"prioritizes a held pointer and resumes after %s",
		(release) => {
			const reader = open();
			reader.refreshPageContent([16, 18]);
			container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
			for (let index = 0; index < 4; index++) frame();
			expect(callbacks.size).toBe(0);
			for (const index of [16, 18])
				expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
			if (release === "blur") window.dispatchEvent(new Event(release));
			else document.dispatchEvent(new MouseEvent(release, { bubbles: true, button: 0 }));
			frame();
			for (const index of [16, 18])
				expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
			frame();
			expect(scrollportElement(16).style.contentVisibility).toBe("visible");
			expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
			finishPreparation();
			for (const index of [16, 18])
				expect(scrollportElement(index).style.contentVisibility).toBe("visible");
		},
	);

	it("keeps moving faces and underlays ready while background preparation is paused", () => {
		const reader = open();
		reader.refreshPageContent([16, 18]);
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		const engine = getFlipBookInternals(reader);
		engine.onDragStart({ center: { x: 700 } });
		engine.onDragUpdate({ center: { x: 600 } });
		for (const index of [13, 14, 15, 16])
			expect(scrollportElement(index).style.contentVisibility).toBe("visible");
	});

	it.each(["flipNext", "flipPrev"] as const)(
		"keeps optional chapter layout out of an active %s animation without native idle scheduling",
		async (method) => {
			const reader = open();
			reader.refreshPageContent([18]);
			frame();
			const leaf = getFlipBookInternals(reader).leaves[method === "flipNext" ? 7 : 6];
			let finish!: () => void;
			vi.spyOn(leaf, "flipToPosition").mockImplementation(
				() =>
					new Promise<void>((resolve) => {
						finish = resolve;
					}),
			);
			const turning = method === "flipNext" ? reader.flipNext() : reader.flipPrev();
			reader.refreshPageContent([18]);
			const ready = vi.fn();
			reader.onPageContentPrepared(ready);
			try {
				for (let index = 0; index < 4; index++) frame();
				expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
				expect(ready).not.toHaveBeenCalled();
			} finally {
				finish();
				await turning;
			}
			finishPreparation();
			expect(scrollportElement(18).style.contentVisibility).toBe("visible");
			expect(ready).toHaveBeenCalledOnce();
		},
	);

	it("resumes frame-scheduled optional layout only after the last overlapping turn ends", async () => {
		const reader = open();
		const finish: (() => void)[] = [];
		for (const index of [7, 8]) {
			vi.spyOn(getFlipBookInternals(reader).leaves[index], "flipToPosition").mockImplementation(
				() =>
					new Promise<void>((resolve) => {
						finish.push(resolve);
					}),
			);
		}
		const first = reader.flipNext();
		const second = reader.flipNext();
		expect(getFlipBookInternals(reader).activeFlips.size).toBe(2);
		reader.refreshPageContent([20]);
		try {
			finish[0]();
			await first;
			for (let index = 0; index < 4; index++) frame();
			expect(scrollportElement(20).style.contentVisibility).toBe("hidden");
		} finally {
			for (const complete of finish) complete();
			await Promise.all([first, second]);
		}
		finishPreparation();
		expect(scrollportElement(20).style.contentVisibility).toBe("visible");
	});

	it("keeps frame-scheduled background layout paused through a drag's release animation", async () => {
		const reader = open();
		const engine = getFlipBookInternals(reader);
		engine.onDragStart({ center: { x: 700 } });
		engine.onDragUpdate({ center: { x: 600 } });
		let finish!: () => void;
		const animation = new Promise<void>((resolve) => {
			finish = resolve;
		});
		vi.spyOn(engine.leaves[7], "flipToPosition").mockReturnValue(animation);
		engine.onDragEnd({ center: { x: 600 }, velocityX: -1 });
		reader.refreshPageContent([18]);
		try {
			for (let index = 0; index < 4; index++) frame();
			expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
			for (const index of [13, 14, 15, 16])
				expect(scrollportElement(index).style.contentVisibility).toBe("visible");
		} finally {
			finish();
			await animation;
		}
		finishPreparation();
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
	});

	it("prepares at most one covered page per native idle period without input", () => {
		useIdlePreparation();
		const reader = open();
		reader.refreshPageContent([16, 18]);
		expect(idleCallbacks.size).toBe(0);
		frame();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
		expect(idleCallbacks.size).toBe(1);
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
		expect(idleCallbacks.size).toBe(1);
		idle();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("visible");
		expect(idleCallbacks.size).toBe(0);
	});

	it("cancels native idle preparation before held input and resumes after release", () => {
		useIdlePreparation();
		const reader = open();
		reader.refreshPageContent([16, 18]);
		frame();
		const stale = Array.from(idleCallbacks.values());
		expect(stale).toHaveLength(1);
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(idleCallbacks.size).toBe(0);
		for (const callback of stale) callback({ didTimeout: false, timeRemaining: () => 10 });
		for (let index = 0; index < 4; index++) {
			frame();
			idle();
		}
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
		document.dispatchEvent(new MouseEvent("pointerup", { bubbles: true, button: 0 }));
		frame();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("hidden");
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
		finishIdlePreparation();
		for (const index of [16, 18])
			expect(scrollportElement(index).style.contentVisibility).toBe("visible");
	});

	it("reverts an uncommitted native idle write when input arrives", () => {
		useIdlePreparation();
		const reader = open();
		reader.refreshPageContent([16]);
		frame();
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(callbacks.size).toBe(1);
		const preparedScrollportElements = (
			reader as unknown as { preparedContent: WeakSet<DomElement> }
		).preparedContent;
		expect(preparedScrollportElements.has(scrollportElement(16))).toBe(true);
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		expect(preparedScrollportElements.has(scrollportElement(16))).toBe(false);
		expect(callbacks.size).toBe(0);
		for (let index = 0; index < 3; index++) {
			frame();
			idle();
			expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		}
		document.dispatchEvent(new MouseEvent("pointerup", { bubbles: true, button: 0 }));
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("reverts the final uncommitted native idle write when input arrives", () => {
		useIdlePreparation();
		const reader = open();
		finishIdlePreparation();
		reader.refreshPageContent([16]);
		frame();
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		document.dispatchEvent(new MouseEvent("pointerup", { bubbles: true, button: 0 }));
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it.each(["wheel", "touchmove"] as const)(
		"reverts an uncommitted native idle write when %s scroll input arrives",
		(type) => {
			useIdlePreparation();
			const reader = open();
			reader.refreshPageContent([16]);
			frame();
			idle();
			expect(scrollportElement(16).style.contentVisibility).toBe("visible");
			const input =
				type === "touchmove"
					? new TouchEvent(type, {
							bubbles: true,
							cancelable: true,
							touches: [new Touch({ identifier: 1, target: container, pageX: 0, pageY: 10 })],
						})
					: new WheelEvent(type, { bubbles: true, cancelable: true });
			container.dispatchEvent(input);
			expect(input.defaultPrevented).toBe(false);
			expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
			frame();
			expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
			idle();
			expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		},
	);

	it("reverts an uncommitted native idle write when retained layout is disabled", () => {
		useIdlePreparation();
		book = new FlipBook({
			pagesCount: pages.length,
			initialTurnedLeaves: [0, 1, 2, 3, 4, 5, 6],
			leavesBuffer: 1,
			keepPageContentLayout: false,
			coverPageIndices: "auto",
			enableHistory: false,
		});
		book.render(container);
		book.jumpToPage(17);
		frame();
		expect(idleCallbacks.size).toBe(1);
		idle();
		expect(scrollportElement(19).style.contentVisibility).toBe("visible");
		expect(scrollportElement(20).style.contentVisibility).toBe("hidden");
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(scrollportElement(19).style.contentVisibility).toBe("hidden");
		expect(idleCallbacks.size).toBe(0);
		document.dispatchEvent(new MouseEvent("pointerup", { bubbles: true, button: 0 }));
		frame();
		expect(scrollportElement(19).style.contentVisibility).toBe("hidden");
		idle();
		expect(scrollportElement(19).style.contentVisibility).toBe("visible");
	});

	it("does not revert native idle preparation after its first rendering frame", () => {
		useIdlePreparation();
		const reader = open();
		reader.refreshPageContent([16]);
		frame();
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		frame();
		expect(callbacks.size).toBe(0);
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("does not retract uncommitted layout that navigation has made required", () => {
		useIdlePreparation();
		const reader = open();
		reader.refreshPageContent([16]);
		frame();
		idle();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		reader.jumpToPage(15);
		container.dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("uses native idle periods during a non-input programmatic animation", async () => {
		useIdlePreparation();
		const reader = open();
		const engine = getFlipBookInternals(reader);
		const leaf = engine.leaves[7];
		let finish!: () => void;
		vi.spyOn(leaf, "flipToPosition").mockImplementation(
			() =>
				new Promise<void>((resolve) => {
					finish = resolve;
				}),
		);
		const turning = reader.flipNext();
		reader.refreshPageContent([18]);
		expect(engine.activeFlips.size).toBe(1);
		frame();
		expect(idleCallbacks.size).toBe(1);
		idle();
		expect(engine.activeFlips.size).toBe(1);
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
		finish();
		await turning;
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
	});

	it("holds native idle preparation for a manual drag and uses its release animation", async () => {
		useIdlePreparation();
		const reader = open();
		const engine = getFlipBookInternals(reader);
		engine.onDragStart({ center: { x: 700 } });
		engine.onDragUpdate({ center: { x: 600 } });
		reader.refreshPageContent([18]);
		frame();
		idle();
		expect(idleCallbacks.size).toBe(0);
		expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
		let finish!: () => void;
		const animation = new Promise<void>((resolve) => {
			finish = resolve;
		});
		vi.spyOn(engine.leaves[7], "flipToPosition").mockReturnValue(animation);
		engine.onDragEnd({ center: { x: 600 }, velocityX: -1 });
		frame();
		expect(idleCallbacks.size).toBe(1);
		idle();
		expect(engine.activeFlips.size).toBe(1);
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
		finish();
		await animation;
	});

	it("does not use an idle callback without its cancellation counterpart", () => {
		const requestIdle = vi.fn(() => 1);
		vi.stubGlobal("requestIdleCallback", requestIdle);
		const reader = open();
		reader.refreshPageContent([16]);
		frame();
		frame();
		expect(requestIdle).not.toHaveBeenCalled();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("restores consumer accessibility and opacity values on promotion and teardown", () => {
		pages[18].style.opacity = "0.6";
		pages[18].setAttribute("inert", "kept");
		pages[18].setAttribute("aria-hidden", "false");
		scrollportElement(18).setAttribute("aria-hidden", "false");
		const reader = open();
		expect(pages[18].getAttribute("aria-hidden")).toBe("true");
		reader.jumpToPage(17);
		expect(pages[18].style.opacity).toBe("0.6");
		expect(pages[18].getAttribute("inert")).toBe("kept");
		expect(pages[18].getAttribute("aria-hidden")).toBe("false");
		reader.jumpToPage(13);
		reader.destroy();
		expect(pages[18].getAttribute("aria-hidden")).toBe("false");
		expect(scrollportElement(18).getAttribute("aria-hidden")).toBe("false");
		expect(scrollportElement(18).hasAttribute("inert")).toBe(false);
		expect(container.querySelectorAll(".flipbook-layout-dormant")).toHaveLength(0);
	});

	it("cancels stale work and restores masks when rendered again or destroyed", () => {
		const reader = open();
		reader.refreshPageContent([16, 18]);
		const stale = Array.from(callbacks.values());
		reader.render(container);
		expect(callbacks.size).toBe(0);
		for (const callback of stale) callback(performance.now());
		expect(callbacks.size).toBe(0);
		reader.refreshPageContent([16, 18]);
		reader.destroy();
		for (const callback of callbacks.values()) callback(performance.now());
		expect(callbacks.size).toBe(0);
		expect(document.querySelectorAll(".flipbook-layout-dormant")).toHaveLength(0);
	});

	it("ignores invalid slots and leaves empty retained slots dormant", () => {
		scrollportElement(16).firstElementChild?.replaceChildren();
		const reader = open();
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		reader.refreshPageContent([-1, 1000]);
		reader.refreshPageContent([]);
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		scrollportElement(16).firstElementChild?.append(document.createTextNode("Materialized"));
		reader.refreshPageContent([16]);
		finishPreparation();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("lets keyboard input preempt background layout and ignores secondary pointers", () => {
		const reader = open();
		reader.refreshPageContent([16]);
		frame();
		document.dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowLeft" }));
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		reader.refreshPageContent([16]);
		document.dispatchEvent(new MouseEvent("pointerdown", { button: 2 }));
		finishPreparation();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		reader.refreshPageContent([16]);
		const secondary = new MouseEvent("pointerdown", { button: 0 });
		Object.defineProperty(secondary, "isPrimary", { value: false });
		document.dispatchEvent(secondary);
		const release = new MouseEvent("pointerup", { button: 0 });
		Object.defineProperty(release, "isPrimary", { value: false });
		document.dispatchEvent(release);
		finishPreparation();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
	});

	it("notifies adapters only after the covered layout queue has drained", () => {
		const reader = open();
		const immediate = vi.fn();
		reader.onPageContentPrepared(immediate)();
		expect(immediate).toHaveBeenCalledOnce();
		reader.refreshPageContent([16, 18]);
		const ready = vi.fn();
		reader.onPageContentPrepared(ready);
		frame();
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(scrollportElement(18).style.contentVisibility).toBe("hidden");
		expect(ready).not.toHaveBeenCalled();
		frame();
		expect(ready).toHaveBeenCalledOnce();
		expect(scrollportElement(18).style.contentVisibility).toBe("visible");
	});

	it("cancels a retired adapter subscription without dropping other listeners", () => {
		const reader = open();
		reader.refreshPageContent([16]);
		const stale = vi.fn(),
			ready = vi.fn();
		const cancel = reader.onPageContentPrepared(stale);
		reader.onPageContentPrepared(ready);
		cancel();
		cancel();
		finishPreparation();
		expect(stale).not.toHaveBeenCalled();
		expect(ready).toHaveBeenCalledOnce();
	});

	it.each(["render", "destroy"] as const)(
		"releases adapter waiters when preparation is cancelled by %s",
		(method) => {
			const reader = open();
			reader.refreshPageContent([16]);
			const ready = vi.fn();
			reader.onPageContentPrepared(ready);
			if (method === "render") reader.render(container);
			else reader.destroy();
			expect(ready).toHaveBeenCalledOnce();
			expect(callbacks.size).toBe(0);
		},
	);

	it("lets a real press preempt a queued hover without disabling later previews", async () => {
		vi.useFakeTimers();
		try {
			const reader = open();
			vi.spyOn(container, "getBoundingClientRect").mockReturnValue(new DOMRect(0, 0, 800, 600));
			container.dispatchEvent(
				new MouseEvent("mousemove", { bubbles: true, clientX: 750, clientY: 300 }),
			);
			expect(container.querySelector(".page--folded")).toBeNull();
			pages[14].dispatchEvent(new MouseEvent("pointerdown", { bubbles: true, button: 0 }));
			await vi.advanceTimersByTimeAsync(20);
			expect(container.querySelector(".page--folded")).toBeNull();
			document.dispatchEvent(new MouseEvent("pointerup", { bubbles: true, button: 0 }));
			container.dispatchEvent(
				new MouseEvent("mousemove", { bubbles: true, clientX: 750, clientY: 300 }),
			);
			await vi.advanceTimersByTimeAsync(20);
			expect(container.querySelectorAll(".page--folded")).toHaveLength(2);
			reader.destroy();
		} finally {
			vi.useRealTimers();
		}
	});

	it("drops queued previews when the reader is destroyed", async () => {
		vi.useFakeTimers();
		try {
			const reader = open();
			vi.spyOn(container, "getBoundingClientRect").mockReturnValue(new DOMRect(0, 0, 800, 600));
			const initial = vi.getTimerCount();
			container.dispatchEvent(
				new MouseEvent("mousemove", { bubbles: true, clientX: 750, clientY: 300 }),
			);
			expect(vi.getTimerCount()).toBe(initial + 1);
			reader.destroy();
			expect(vi.getTimerCount()).toBe(initial);
			await vi.advanceTimersByTimeAsync(20);
			expect(container.querySelector(".page--folded")).toBeNull();
		} finally {
			vi.useRealTimers();
		}
	});

	it("holds background layout through a content commit and resumes behind a fresh barrier", () => {
		const reader = open();
		const release = reader.holdPreparedPageContent();
		expect(release).toBeTypeOf("function");
		const ready = vi.fn();
		reader.onPageContentPrepared(ready);
		expect(ready).not.toHaveBeenCalled();
		reader.refreshPageContent([16]);
		expect(callbacks.size).toBe(0);
		expect(reader.holdPreparedPageContent()).toBeUndefined();
		release?.();
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("hidden");
		frame();
		expect(scrollportElement(16).style.contentVisibility).toBe("visible");
		expect(ready).toHaveBeenCalledOnce();
		release?.();
		expect(callbacks.size).toBe(0);
	});

	it.each(["render", "destroy"] as const)(
		"expires content holds when %s cancels the update",
		(method) => {
			const reader = open();
			const release = reader.holdPreparedPageContent();
			const ready = vi.fn();
			reader.onPageContentPrepared(ready);
			if (method === "render") reader.render(container);
			else reader.destroy();
			expect(ready).toHaveBeenCalledOnce();
			release?.();
			expect(callbacks.size).toBe(0);
		},
	);

	it("requires an explicit buffer and feature opt-in", () => {
		book = new FlipBook({
			pagesCount: pages.length,
			keepPageContentLayout: true,
			enableHistory: false,
		});
		book.refreshPageContent([1]);
		book.render(container);
		book.refreshPageContent([1]);
		expect(container.querySelectorAll(".flipbook-layout-dormant")).toHaveLength(0);
		book.destroy();
		book = new FlipBook({ pagesCount: pages.length, leavesBuffer: 0, enableHistory: false });
		book.render(container);
		book.refreshPageContent([1]);
		expect(container.querySelectorAll(".flipbook-layout-dormant")).toHaveLength(0);
	});

	it.each(["requestAnimationFrame", "cancelAnimationFrame"])(
		"prepares synchronously when %s is unavailable",
		(name) => {
			vi.stubGlobal(name, undefined);
			const reader = open();
			reader.refreshPageContent([16, 18]);
			for (const index of [16, 18])
				expect(scrollportElement(index).style.contentVisibility).toBe("visible");
		},
	);
});
