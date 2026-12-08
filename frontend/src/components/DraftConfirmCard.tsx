import React from 'react';
import { CheckCircle2, Clock, BookOpen, ShieldAlert, XCircle, Loader2, Sparkles } from 'lucide-react';
import type { PlanDraftVO } from '../types';

interface Props {
  draft: PlanDraftVO;
  confirming: boolean;
  onConfirm: (draftId: number) => void;
  onDiscard: (draftId: number) => void;
  onOpenChapter: (chapterTitle: string) => void;
}

export const DraftConfirmCard: React.FC<Props> = ({
  draft,
  confirming,
  onConfirm,
  onDiscard,
  onOpenChapter,
}) => {
  const { payload } = draft;
  const isReschedule = draft.draftType === 'RESCHEDULE';
  const dailyTotals = payload.dailyTotals || {};

  return (
    <div className="mt-3 rounded-2xl border-2 border-indigo-200 bg-white shadow-sm overflow-hidden">
      {/* Header */}
      <div className="px-4 py-3 bg-indigo-50/80 border-b border-indigo-100 flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Sparkles className="w-4 h-4 text-indigo-600 shrink-0" />
          <div>
            <div className="text-sm font-semibold text-indigo-950">
              {isReschedule ? '智能重排提案（待确认）' : payload.title || '待确认复习计划草稿'}
            </div>
            <div className="text-xs text-indigo-700">
              目标日期：{payload.examDate} · 工作日 ≤ {payload.weekdayLimitMin}m · 周末 ≤{' '}
              {payload.weekendLimitMin}m
            </div>
          </div>
        </div>
        <span
          className={`px-2 py-0.5 rounded-full text-[11px] font-medium ${
            draft.validationPassed
              ? 'bg-emerald-100 text-emerald-700'
              : 'bg-amber-100 text-amber-700'
          }`}
        >
          {draft.validationPassed ? '✓ 时长与出处校验通过' : '⚠ 存在校验告警'}
        </span>
      </div>

      {/* Warning notice: Not written yet */}
      <div className="px-4 py-2 bg-amber-50/70 border-b border-amber-100 flex items-center gap-2 text-xs text-amber-800">
        <ShieldAlert className="w-4 h-4 shrink-0 text-amber-600" />
        <span>
          当前为<strong>待确认草稿</strong>，尚未写入 MySQL 正式日程或本地 <code>schedule.txt</code>。
        </span>
      </div>

      {/* Reschedule Diff Preview if RESCHEDULE */}
      {isReschedule && payload.rescheduleDiffs && payload.rescheduleDiffs.length > 0 && (
        <div className="px-4 py-3 bg-slate-50 border-b border-slate-100">
          <div className="text-xs font-semibold text-slate-700 mb-2">
            变更对比（共 {payload.rescheduleDiffs.length} 项调整）：
          </div>
          <div className="space-y-1.5 max-h-40 overflow-y-auto">
            {payload.rescheduleDiffs.map((diff, idx) => (
              <div
                key={idx}
                className="text-xs bg-white p-2 rounded-lg border border-slate-200 flex flex-col gap-0.5"
              >
                <div className="font-medium text-slate-800">{diff.taskName}</div>
                <div className="text-slate-500 flex flex-wrap items-center gap-2">
                  <span className="line-through text-rose-500">
                    {diff.beforeDate} ({diff.beforeMinutes}m)
                  </span>
                  <span>→</span>
                  <span className="font-semibold text-emerald-600">
                    {diff.afterDate} ({diff.afterMinutes}m)
                  </span>
                  <span className="text-slate-400">· {diff.reason}</span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Task list */}
      <div className="p-3 max-h-64 overflow-y-auto space-y-2">
        {payload.tasks.map((task, idx) => (
          <div
            key={idx}
            className={`p-2.5 rounded-xl border text-xs transition ${
              task.changed
                ? 'bg-indigo-50/60 border-indigo-300'
                : 'bg-slate-50/70 border-slate-200/80'
            }`}
          >
            <div className="flex items-start justify-between gap-2">
              <div className="font-medium text-slate-900 flex items-center gap-1.5">
                {task.changed && (
                  <span className="px-1.5 py-0.5 rounded bg-indigo-600 text-white text-[10px]">
                    已调整
                  </span>
                )}
                <span>{task.taskName}</span>
              </div>
              <div className="shrink-0 flex items-center gap-1.5 text-slate-600">
                <span className="px-1.5 py-0.5 rounded bg-white border border-slate-200 font-mono text-[11px]">
                  {task.taskDate}
                </span>
                <span className="inline-flex items-center gap-0.5 text-indigo-700 font-medium">
                  <Clock className="w-3 h-3" />
                  {task.estimatedMinutes}m
                </span>
              </div>
            </div>
            <div className="mt-1.5 flex items-center gap-2 flex-wrap">
              <button
                type="button"
                onClick={() => onOpenChapter(task.sourceChapter)}
                className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-white border border-indigo-200 text-indigo-700 hover:bg-indigo-50 text-[11px] transition"
              >
                <BookOpen className="w-3 h-3" />
                {task.sourceChapter}
              </button>
              <span className="text-slate-500 text-[11px] line-clamp-1">{task.sourceDetail}</span>
            </div>
          </div>
        ))}
      </div>

      {/* Daily totals bar */}
      {Object.keys(dailyTotals).length > 0 && (
        <div className="px-4 py-2 bg-slate-50 border-t border-slate-100 flex flex-wrap gap-1.5">
          {Object.entries(dailyTotals).map(([date, mins]) => (
            <span
              key={date}
              className="px-2 py-0.5 rounded-full bg-white border border-slate-200 text-[11px] text-slate-600"
            >
              {date.slice(5)}: <strong>{mins}m</strong>
            </span>
          ))}
        </div>
      )}

      {/* Action buttons */}
      <div className="px-4 py-3 bg-white border-t border-slate-100 flex items-center justify-end gap-2">
        <button
          type="button"
          onClick={() => onDiscard(draft.id)}
          disabled={confirming}
          className="px-3 py-1.5 rounded-lg border border-slate-200 text-xs text-slate-600 hover:bg-slate-50 inline-flex items-center gap-1 transition"
        >
          <XCircle className="w-3.5 h-3.5" />
          放弃草稿
        </button>
        <button
          type="button"
          onClick={() => onConfirm(draft.id)}
          disabled={confirming || !draft.validationPassed}
          className="px-4 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-medium inline-flex items-center gap-1.5 shadow-sm transition disabled:opacity-50"
        >
          {confirming ? (
            <Loader2 className="w-3.5 h-3.5 animate-spin" />
          ) : (
            <CheckCircle2 className="w-3.5 h-3.5" />
          )}
          {isReschedule ? '确认应用调整并更新日程' : '确认写入日程 (schedule.txt)'}
        </button>
      </div>
    </div>
  );
};
