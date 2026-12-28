import { vi } from "vitest";

interface MockFlipBookInstance {
	render: ReturnType<typeof vi.fn>;
	destroy: ReturnType<typeof vi.fn>;
	setDownloadConfig: ReturnType<typeof vi.fn>;
	refreshPageContent: ReturnType<typeof vi.fn>;
	onPageContentPrepared: ReturnType<typeof vi.fn>;
	holdPreparedPageContent: ReturnType<typeof vi.fn>;
	flipNext: ReturnType<typeof vi.fn>;
	flipPrev: ReturnType<typeof vi.fn>;
	flipToPage: ReturnType<typeof vi.fn>;
	jumpToPage: ReturnType<typeof vi.fn>;
	restorePage: ReturnType<typeof vi.fn>;
	getDownloadConfig: ReturnType<typeof vi.fn>;
	getTocPageIndex: ReturnType<typeof vi.fn>;
	getMouseMode: ReturnType<typeof vi.fn>;
	setMouseMode: ReturnType<typeof vi.fn>;
	getFlipAxis: ReturnType<typeof vi.fn>;
	bookElement: HTMLElement | null;
	options: Record<string, unknown>;
	currentPageIndex: number;
	totalPages: number;
	isFirstPage: boolean;
	isLastPage: boolean;
}

export const mocked: {
	instances: MockFlipBookInstance[];
	MockFlipBook: new (options: Record<string, unknown>) => MockFlipBookInstance;
} = {
	instances: [],
	MockFlipBook: class {
		render = vi.fn();
		destroy = vi.fn();
		setDownloadConfig = vi.fn();
		refreshPageContent = vi.fn();
		flipNext = vi.fn().mockResolvedValue(undefined);
		flipPrev = vi.fn().mockResolvedValue(undefined);
		flipToPage = vi.fn().mockResolvedValue(undefined);
		jumpToPage = vi.fn();
		restorePage = vi.fn();
		getDownloadConfig = vi.fn().mockReturnValue(undefined);
		getTocPageIndex = vi.fn().mockReturnValue(4);
		getMouseMode = vi.fn().mockReturnValue("turn");
		setMouseMode = vi.fn();
		getFlipAxis = vi.fn().mockReturnValue("horizontal");
		holdPreparedPageContent = vi.fn(() => () => {});
		onPageContentPrepared = vi.fn((ready: () => void) => {
			ready();
			return () => {};
		});
		bookElement: HTMLElement | null = null;
		currentPageIndex = 0;
		totalPages = 0;
		isFirstPage = true;
		isLastPage = false;
		options: Record<string, unknown>;

		constructor(options: Record<string, unknown>) {
			this.options = options;
			const turnedLeaves = Array.isArray(options.initialTurnedLeaves)
				? (options.initialTurnedLeaves as number[])
				: [];
			const pagesCount = typeof options.pagesCount === "number" ? options.pagesCount : 0;
			this.totalPages = pagesCount;
			if (turnedLeaves.length > 0 && pagesCount > 0) {
				const firstVisiblePage = Math.max(...turnedLeaves) * 2 + 1;
				this.currentPageIndex =
					firstVisiblePage >= pagesCount ? (Math.ceil(pagesCount / 2) - 1) * 2 : firstVisiblePage;
			}
			mocked.instances.push(this);
		}
	},
};
