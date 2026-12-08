import React from 'react';
import { X, ArrowRight, CheckCircle2, ShieldAlert, Loader2, Sparkles } from 'lucide-react';
import type { PlanDraftVO } from '../types';

interface Props {
  draft: PlanDraftVO | null;
  confirming: boolean;
  onConfirm: (draftId: number) => void;
  onDiscard: (draftId: number) => void;
  onClose: () => void;
}

export const RescheduleDiffModal: React.FC<Props> = ({
  draft,
  confirming,
  onConfirm,
  onDiscard,
  onClose,
}) => {
  if (!draft) return null;

  const diffs = draft.payload.rescheduleDiffs || [];

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4">
      <div className="w-full max-w-2xl bg-white rounded-2xl shadow-2xl border border-slate-200 overflow-hidden flex flex-col max-h-[85vh]">
        <div className="px-6 py-4 bg-gradient-to-r from-indigo-600 to-violet-600 text-white flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Sparkles className="w-5 h-5" />
            <div>
              <h3 className="font-semibold text-base">智能进度 / 逾期重排对比方案</h3>
              <p className="text-xs text-indigo-100">
                每日上限：工作日 ≤ {draft.payload.weekdayLimitMin} 分钟 · 周末 ≤{' '}
                {draft.payload.weekendLimitMin} 分钟
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg hover:bg-white/10 transition"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="px-6 py-2.5 bg-amber-50 border-b border-amber-100 flex items-center gap-2 text-xs text-amber-800">
          <ShieldAlert className="w-4 h-4 shrink-0 text-amber-600" />
          <span>
            安全门禁保护：在您点击「确认应用调整」前，原已确认计划和本地 <code>schedule.txt</code>{' '}
            均<strong>不会被修改</strong>。
          </span>
        </div>

        <div className="p-6 overflow-y-auto space-y-3 flex-1">
          {diffs.length === 0 ? (
            <div className="text-center py-8 text-sm text-slate-500">
              所有任务排期均已在合理日期内，无需变更。
            </div>
          ) : (
            diffs.map((item, idx) => (
              <div
                key={idx}
                className="p-4 rounded-xl border border-slate-200 bg-slate-50/70 space-y-2"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-sm text-slate-900">{item.taskName}</span>
                  <span className="text-xs px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200">
                    {item.sourceChapter}
                  </span>
                </div>
                <div className="flex items-center gap-3 text-xs">
                  <div className="flex-1 p-2 rounded-lg bg-rose-50 border border-rose-200 text-rose-700">
                    <div className="text-[10px] uppercase tracking-wider text-rose-500">调整前</div>
                    <div className="font-mono font-semibold mt-0.5">
                      {item.beforeDate} · {item.beforeMinutes} 分钟
                    </div>
                  </div>
                  <ArrowRight className="w-4 h-4 text-slate-400 shrink-0" />
                  <div className="flex-1 p-2 rounded-lg bg-emerald-50 border border-emerald-200 text-emerald-700">
                    <div className="text-[10px] uppercase tracking-wider text-emerald-600">调整后</div>
                    <div className="font-mono font-semibold mt-0.5">
                      {item.afterDate} · {item.afterMinutes} 分钟
                    </div>
                  </div>
                </div>
                <div className="text-xs text-slate-500">原因：{item.reason}</div>
              </div>
            ))
          )}
        </div>

        <div className="px-6 py-4 bg-slate-50 border-t border-slate-200 flex items-center justify-end gap-3">
          <button
            type="button"
            onClick={() => onDiscard(draft.id)}
            disabled={confirming}
            className="px-4 py-2 rounded-xl border border-slate-300 text-xs font-medium text-slate-700 hover:bg-white transition"
          >
            取消并放弃提案
          </button>
          <button
            type="button"
            onClick={() => onConfirm(draft.id)}
            disabled={confirming}
            className="px-5 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-medium inline-flex items-center gap-1.5 shadow-sm transition disabled:opacity-50"
          >
            {confirming ? (
              <Loader2 className="w-4 h-4 animate-spin" />
            ) : (
              <CheckCircle2 className="w-4 h-4" />
            )}
            确认应用调整
          </button>
        </div>
      </div>
    </div>
  );
};
