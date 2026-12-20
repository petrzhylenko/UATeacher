import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * Loads data on mount and whenever {@code key} changes (pass the values the loader depends on); keeps the
 * last value while reloading.
 */
export function useLoad<T>(load: () => Promise<T>, key: unknown[]) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState<unknown>();
  const loader = useRef(load);
  useEffect(() => {
    loader.current = load;
  });
  const k = JSON.stringify(key);
  const reload = useCallback(async () => {
    try {
      setData(await loader.current());
      setError(undefined);
    } catch (e) {
      setError(e);
    }
  }, []);
  useEffect(() => {
    let alive = true;
    loader.current().then(
      (d) => {
        if (alive) {
          setData(d);
          setError(undefined);
        }
      },
      (e) => {
        if (alive) setError(e);
      },
    );
    return () => {
      alive = false;
    };
  }, [k]);
  return { data, error, reload };
}
