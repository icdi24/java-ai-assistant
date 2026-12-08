import React, { useEffect, useRef, useState } from 'react';
import { Send, Plus, Sparkles, Loader2, MessageSquare } from 'lucide-react';
import type { ChatSessionVO, PlanDraftVO } from '../types';
import { DraftConfirmCard } from './DraftConfirmCard';

interface Props {
  sessions: ChatSessionVO[];
  activeSession: ChatSessionVO | null;
  activeDraft: PlanDraftVO | null;
  sending: boolean;
  confirming: boolean;
  onSelectSession: (sessionId: number) => void;
  onNewSession: () => void;
  onSendMessage: (text: string) => void;
  onConfirmDraft: (draftId: number) => void;
  onDiscardDraft: (draftId: number) => void;
  onOpenChapter: (chapterTitle: string) => void;
}

const QUICK_PROMPTS = [
  '下周考Java，工作日每天只有45分钟',
  '周五有事，把练习移到周六',
  '我这几天落下了，帮我把剩下的任务重新排一下',
];

export const ChatPanel: React.FC<Props> = ({
  sessions,
  activeSession,
  activeDraft,
  sending,
  confirming,
  onSelectSession,
  onNewSession,
  onSendMessage,
  onConfirmDraft,
  onDiscardDraft,
  onOpenChapter,
}) => {
  const [input, setInput] = useState('');
  const bottomRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [activeSession?.messages?.length, activeDraft?.id, sending]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const text = input.trim();
    if (!text || sending) return;
    setInput('');
    onSendMessage(text);
  };

  return (
    <div className="h-full flex flex-col bg-white border-r border-slate-200">
      {/* Session selector bar */}
      <div className="px-4 py-3 border-b border-slate-200 flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 min-w-0 flex-1">
          <MessageSquare className="w-4 h-4 text-indigo-600 shrink-0" />
          <select
            value={activeSession?.id || ''}
            onChange={(e) => onSelectSession(Number(e.target.value))}
            className="text-xs font-medium text-slate-800 bg-slate-50 border border-slate-200 rounded-lg px-2.5 py-1.5 max-w-[240px] truncate focus:outline-none focus:ring-2 focus:ring-indigo-500"
          >
            {sessions.map((s) => (
              <option key={s.id} value={s.id}>
                {s.title}
              </option>
            ))}
          </select>
        </div>
        <button
          type="button"
          onClick={onNewSession}
          className="px-2.5 py-1.5 rounded-lg border border-slate-200 hover:bg-slate-50 text-xs text-slate-700 inline-flex items-center gap-1 transition"
        >
          <Plus className="w-3.5 h-3.5" />
          新对话
        </button>
      </div>

      {/* Chat message stream */}
      <div className="flex-1 overflow-y-auto p-4 space-y-4 bg-slate-50/40">
        {(!activeSession || activeSession.messages.length === 0) && (
          <div className="py-8 px-4 text-center space-y-4">
            <div className="w-12 h-12 mx-auto rounded-2xl bg-indigo-100 text-indigo-600 flex items-center justify-center">
              <Sparkles className="w-6 h-6" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-slate-800">开始规划你的 Java 期末复习</h3>
              <p className="text-xs text-slate-500 mt-1">
                输入考试时间与每日可用时长，我会结合课程大纲生成带出处且严格控时的复习计划。
              </p>
            </div>
            <div className="flex flex-wrap justify-center gap-2 pt-2">
              {QUICK_PROMPTS.map((prompt) => (
                <button
                  key={prompt}
                  type="button"
                  onClick={() => onSendMessage(prompt)}
                  disabled={sending}
                  className="px-3 py-1.5 rounded-full bg-white border border-indigo-200 text-xs text-indigo-700 hover:bg-indigo-50 transition shadow-xs"
                >
                  “{prompt}”
                </button>
              ))}
            </div>
          </div>
        )}

        {activeSession?.messages.map((msg, idx) => (
          <div
            key={idx}
            className={`flex ${msg.role === 'user' ? 'justify-end' : 'justify-start'}`}
          >
            <div
              className={`max-w-[88%] rounded-2xl px-4 py-2.5 text-sm leading-relaxed whitespace-pre-wrap ${
                msg.role === 'user'
                  ? 'bg-indigo-600 text-white rounded-br-sm shadow-xs'
                  : 'bg-white border border-slate-200 text-slate-800 rounded-bl-sm shadow-xs'
              }`}
            >
              {msg.content}
            </div>
          </div>
        ))}

        {sending && (
          <div className="flex justify-start">
            <div className="bg-white border border-slate-200 rounded-2xl px-4 py-2.5 text-xs text-slate-500 inline-flex items-center gap-2">
              <Loader2 className="w-3.5 h-3.5 animate-spin text-indigo-600" />
              AI 正在结合课程资料思考与校验中...
            </div>
          </div>
        )}

        {/* Active pending draft confirmation card */}
        {activeDraft && activeDraft.confirmationStatus === 'DRAFT' && (
          <DraftConfirmCard
            draft={activeDraft}
            confirming={confirming}
            onConfirm={onConfirmDraft}
            onDiscard={onDiscardDraft}
            onOpenChapter={onOpenChapter}
          />
        )}

        <div ref={bottomRef} />
      </div>

      {/* Quick chips when in conversation */}
      {activeSession && activeSession.messages.length > 0 && (
        <div className="px-4 py-2 bg-white border-t border-slate-100 flex gap-1.5 overflow-x-auto">
          {QUICK_PROMPTS.map((p) => (
            <button
              key={p}
              type="button"
              onClick={() => setInput(p)}
              className="shrink-0 px-2.5 py-1 rounded-full bg-slate-100 hover:bg-indigo-50 hover:text-indigo-700 text-[11px] text-slate-600 transition"
            >
              {p}
            </button>
          ))}
        </div>
      )}

      {/* Input box */}
      <form onSubmit={handleSubmit} className="p-3 bg-white border-t border-slate-200">
        <div className="flex items-end gap-2">
          <textarea
            rows={2}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                handleSubmit(e);
              }
            }}
            placeholder="输入学习目标或调整指令（Enter 发送，Shift+Enter 换行）..."
            className="flex-1 resize-none rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
          <button
            type="submit"
            disabled={sending || !input.trim()}
            className="h-10 px-4 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium inline-flex items-center gap-1.5 transition disabled:opacity-50"
          >
            <Send className="w-4 h-4" />
            发送
          </button>
        </div>
      </form>
    </div>
  );
};
