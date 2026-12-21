import { useCallback, useState } from 'react';

/**
 * Runs a user action (a request that changes data): tracks busy state and the error to show, and calls
 * {@code onDone} (usually a reload) after success. {@code run} resolves to whether the action succeeded.
 */
export function useAction(onDone?: () => unknown) {
  const [error, setError] = useState<unknown>();
  const [busy, setBusy] = useState(false);
  const run = useCallback(
    async (action: () => Promise<unknown>) => {
      setBusy(true);
      try {
        await action();
        setError(undefined);
        await onDone?.();
        return true;
      } catch (e) {
        setError(e);
        return false;
      } finally {
        setBusy(false);
      }
    },
    [onDone],
  );
  return { run, error, busy };
}
