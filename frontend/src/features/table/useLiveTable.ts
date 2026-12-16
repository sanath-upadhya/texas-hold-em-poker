import { useCallback, useEffect, useRef, useState } from 'react';
import { useServices } from '../../app/services';
import type { SeatResponse } from '../../core/api/types';
import { emptyChat, withNotices, type ChatState } from '@sanath-upadhya/chat';
import { reduceChat, seatChanges } from '../../core/table/chat';
import type { ConnectionStatus } from '../../core/table/tableConnection';
import { emptyTableView, reduce, type TableView } from '../../core/table/tableView';

/** Chat commands carry ids with this prefix, so their errors show by the chat box. */
const CHAT_COMMAND = 'chat-';

/**
 * Live updates for one table over the shared WebSocket, and its chat. Render it under a `key` of
 * the table id, so switching tables starts from an empty view.
 */
export function useLiveTable(tableId: number): {
  view: TableView;
  status: ConnectionStatus;
  /** The server refused something sent over the socket. */
  socketError: string | null;
  chat: ChatState;
  /** Sends a chat message; false if the connection is down. */
  sendChat: (text: string) => boolean;
  /** The server refused the last chat message (not seated, too fast...). */
  chatError: string | null;
  clearChatError: () => void;
} {
  const { tables } = useServices();
  const [view, setView] = useState<TableView>(emptyTableView);
  const [chat, setChat] = useState<ChatState>(emptyChat);
  const [status, setStatus] = useState<ConnectionStatus>(() => tables.status());
  const [socketError, setSocketError] = useState<string | null>(null);
  const [chatError, setChatError] = useState<string | null>(null);
  const seats = useRef<SeatResponse[] | undefined>(undefined);

  useEffect(() => {
    const offStatus = tables.onStatus(setStatus);
    const stop = tables.watch(tableId, (message) => {
      const now = Date.now();
      if (message.type === 'error') {
        if (message.commandId?.startsWith(CHAT_COMMAND)) setChatError(message.message);
        else setSocketError(message.message);
      } else if (message.type === 'chat' || message.type === 'chatHistory') {
        setChat((current) => reduceChat(current, message, now));
      } else {
        if (message.type === 'state') {
          const changes = seatChanges(seats.current, message.state.seats, now);
          seats.current = message.state.seats;
          if (changes.length > 0) setChat((current) => withNotices(current, changes));
        }
        setView((current) => reduce(current, message, now));
      }
    });
    return () => {
      stop();
      offStatus();
    };
  }, [tables, tableId]);

  const sendChat = useCallback(
    (text: string) => {
      setChatError(null);
      return tables.send({
        type: 'chat',
        tableId,
        commandId:
          CHAT_COMMAND + `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`,
        text,
      });
    },
    [tables, tableId],
  );
  const clearChatError = useCallback(() => setChatError(null), []);

  return { view, status, socketError, chat, sendChat, chatError, clearChatError };
}
