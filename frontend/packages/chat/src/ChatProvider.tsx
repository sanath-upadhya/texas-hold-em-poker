import type { ReactNode } from 'react';
import { ChatContext, DEFAULT_WORDS, type ChatConfig, type ResolvedConfig } from './config.ts';

/** Gives the chat screens your API, avatar and words. Put it inside your QueryClientProvider. */
export function ChatProvider({ config, children }: { config: ChatConfig; children: ReactNode }) {
  const value: ResolvedConfig = {
    api: config.api,
    Avatar: config.Avatar,
    words: { ...DEFAULT_WORDS, ...config.words },
    quickMessages: config.quickMessages ?? [],
    mutesPath: config.mutesPath ?? '/profile#chat',
  };
  return <ChatContext.Provider value={value}>{children}</ChatContext.Provider>;
}
