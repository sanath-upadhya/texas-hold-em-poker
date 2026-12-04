import { useEffect, useState } from 'react';
import { useServices } from '../../app/services';
import type { ConnectionStatus } from '../../core/table/tableConnection';
import { emptyTableView, reduce, type TableView } from '../../core/table/tableView';

/**
 * Live updates for one table over the shared WebSocket. Render it under a `key` of the table id,
 * so switching tables starts from an empty view.
 */
export function useLiveTable(tableId: number): {
  view: TableView;
  status: ConnectionStatus;
  /** The server refused something sent over the socket. */
  socketError: string | null;
} {
  const { tables } = useServices();
  const [view, setView] = useState<TableView>(emptyTableView);
  const [status, setStatus] = useState<ConnectionStatus>(() => tables.status());
  const [socketError, setSocketError] = useState<string | null>(null);

  useEffect(() => {
    const offStatus = tables.onStatus(setStatus);
    const stop = tables.watch(tableId, (message) => {
      if (message.type === 'error') setSocketError(message.message);
      else setView((current) => reduce(current, message, Date.now()));
    });
    return () => {
      stop();
      offStatus();
    };
  }, [tables, tableId]);

  return { view, status, socketError };
}
