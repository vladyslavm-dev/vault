import { patchState, signalStore, withMethods, withState } from '@ngrx/signals';

export type FocusTargetType = 'TRANSFER' | 'APPROVAL' | 'ASSET';

export interface FocusIntent {
  id: string | null;
  tick: string | null;
  target: FocusTargetType;
}

interface NotificationFocusState {
  pendingId: string | null;
  pendingTick: string | null;
  pendingTarget: FocusTargetType | null;
  pendingPage: number | null;
  resolving: boolean;
  awaitingAnchor: boolean;
  activeGlowId: string | null;
  missReason: string | null;
  anchorVersion: number;
}

const initialState: NotificationFocusState = {
  pendingId: null,
  pendingTick: null,
  pendingTarget: null,
  pendingPage: null,
  resolving: false,
  awaitingAnchor: false,
  activeGlowId: null,
  missReason: null,
  anchorVersion: 0,
};

const CONSUMED_TICK_STORAGE_KEY = 'vault.notification.focus.consumedTicks';
const MAX_CONSUMED_TICKS = 200;
const consumedTicks = new Set<string>();
const consumedTickOrder: string[] = [];

const isTrackableTick = (tick: string | null): tick is string =>
  !!tick && tick.includes('-');

const restoreConsumedTicks = (): void => {
  try {
    const raw = sessionStorage.getItem(CONSUMED_TICK_STORAGE_KEY);
    if (!raw) return;
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return;
    for (const value of parsed) {
      if (typeof value !== 'string' || !isTrackableTick(value) || consumedTicks.has(value)) continue;
      consumedTicks.add(value);
      consumedTickOrder.push(value);
    }
  } catch {
    // Best-effort only; focus behavior still works without persisted state.
  }
};

const persistConsumedTicks = (): void => {
  try {
    sessionStorage.setItem(CONSUMED_TICK_STORAGE_KEY, JSON.stringify(consumedTickOrder));
  } catch {
    // Best-effort only; focus behavior still works without persisted state.
  }
};

const rememberConsumedTick = (tick: string | null): void => {
  if (!isTrackableTick(tick) || consumedTicks.has(tick)) return;

  consumedTicks.add(tick);
  consumedTickOrder.push(tick);

  while (consumedTickOrder.length > MAX_CONSUMED_TICKS) {
    const evicted = consumedTickOrder.shift();
    if (!evicted) continue;
    consumedTicks.delete(evicted);
  }

  persistConsumedTicks();
};

restoreConsumedTicks();

export const NotificationFocusStore = signalStore(
  withState(initialState),
  withMethods((store) => {
    let glowCleanup: ReturnType<typeof setTimeout> | null = null;
    let glowSchedule: ReturnType<typeof setTimeout> | null = null;
    let glowSeq = 0;
    const anchorsById = new Map<string, HTMLElement>();
    const idsByElement = new WeakMap<HTMLElement, string>();

    const clearTimers = (): void => {
      if (glowSchedule) {
        clearTimeout(glowSchedule);
        glowSchedule = null;
      }
      if (glowCleanup) {
        clearTimeout(glowCleanup);
        glowCleanup = null;
      }
    };

    return {
      setIntent(intent: FocusIntent): void {
        if (!intent.id) {
          patchState(store, {
            pendingId: null,
            pendingTick: null,
            pendingTarget: null,
            pendingPage: null,
            resolving: false,
            awaitingAnchor: false,
            missReason: null,
          });
          return;
        }

        if (isTrackableTick(intent.tick) && consumedTicks.has(intent.tick)) {
          patchState(store, {
            pendingId: null,
            pendingTick: null,
            pendingTarget: null,
            pendingPage: null,
            resolving: false,
            awaitingAnchor: false,
            missReason: null,
          });
          return;
        }

        patchState(store, {
          pendingId: intent.id,
          pendingTick: intent.tick,
          pendingTarget: intent.target,
          pendingPage: null,
          resolving: false,
          awaitingAnchor: false,
          missReason: null,
        });
      },

      beginResolve(): void {
        if (!store.pendingId()) return;
        patchState(store, {
          resolving: true,
          awaitingAnchor: false,
          missReason: null,
        });
      },

      setResolvedPage(page: number | null): void {
        patchState(store, {
          pendingPage: page,
          resolving: false,
          awaitingAnchor: true,
          missReason: null,
        });
      },

      markAwaitingAnchor(): void {
        patchState(store, {
          resolving: false,
          awaitingAnchor: true,
        });
      },

      activateGlow(id: string, durationMs = 3000): void {
        const seq = ++glowSeq;
        clearTimers();

        patchState(store, { activeGlowId: null });
        glowSchedule = setTimeout(() => {
          if (seq !== glowSeq) return;

          patchState(store, { activeGlowId: id });
          glowSchedule = null;

          glowCleanup = setTimeout(() => {
            if (seq !== glowSeq) return;
            if (store.activeGlowId() === id) {
              patchState(store, { activeGlowId: null });
            }
            glowCleanup = null;
          }, durationMs);
        }, 0);
      },

      completeFocus(): void {
        rememberConsumedTick(store.pendingTick());
        patchState(store, {
          pendingId: null,
          pendingTick: null,
          pendingTarget: null,
          pendingPage: null,
          resolving: false,
          awaitingAnchor: false,
        });
      },

      markMiss(reason: string): void {
        patchState(store, { missReason: reason });
        patchState(store, {
          pendingId: null,
          pendingTick: null,
          pendingTarget: null,
          pendingPage: null,
          resolving: false,
          awaitingAnchor: false,
        });
      },

      clearGlow(): void {
        clearTimers();
        patchState(store, { activeGlowId: null });
      },

      registerAnchor(id: string, element: HTMLElement): void {
        const previousId = idsByElement.get(element);
        if (previousId && previousId !== id) {
          anchorsById.delete(previousId);
        }

        const existing = anchorsById.get(id);
        if (existing !== element) {
          anchorsById.set(id, element);
          patchState(store, { anchorVersion: store.anchorVersion() + 1 });
        }

        idsByElement.set(element, id);
      },

      unregisterAnchor(element: HTMLElement): void {
        const id = idsByElement.get(element);
        if (!id) return;

        const existing = anchorsById.get(id);
        if (existing === element) {
          anchorsById.delete(id);
          patchState(store, { anchorVersion: store.anchorVersion() + 1 });
        }

        idsByElement.delete(element);
      },

      findAnchor(id: string): HTMLElement | null {
        return anchorsById.get(id) ?? null;
      },

      dispose(): void {
        clearTimers();
        anchorsById.clear();
        patchState(store, {
          pendingId: null,
          pendingTick: null,
          pendingTarget: null,
          pendingPage: null,
          resolving: false,
          awaitingAnchor: false,
          activeGlowId: null,
          missReason: null,
          anchorVersion: 0,
        });
      },
    };
  }),
);
