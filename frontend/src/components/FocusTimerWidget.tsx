import React, { useEffect, useState } from 'react';
import { Timer, Play, Pause, Check, X } from 'lucide-react';
import type { StudyTask } from '../types';

interface Props {
  task: StudyTask | null;
  onSubmit: (taskId: number, minutes: number, note: string, markDone: boolean) => Promise<void>;
  onClose: () => void;
}

export const FocusTimerWidget: React.FC<Props> = ({ task, onSubmit, onClose }) => {
  const [seconds, setSeconds] = useState(0);
  const [running, setRunning] = useState(true);
  const [manualMinutes, setManualMinutes] = useState(25);
  const [note, setNote] = useState('');
  const [markDone, setMarkDone] = useState(true);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!task) return;
    setSeconds(0);
    setRunning(true);
    setManualMinutes(task.estimatedMinutes || 25);
    setNote('');
    setMarkDone(true);
  }, [task]);

  useEffect(() => {
    if (!task || !running) return;
    const timer = window.setInterval(() => setSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(timer);
  }, [task, running]);

  if (!task) return null;

  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  const displayClock = `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  const effectiveMinutes = Math.max(1, mins >= 1 ? mins : manualMinutes);

  const handleSave = async () => {
    setSubmitting(true);
    try {
      await onSubmit(task.id, effectiveMinutes, note, markDone);
      onClose();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 backdrop-blur-sm p-4">
      <div className="w-full max-w-md bg-white rounded-2xl shadow-2xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-4 bg-slate-900 text-white flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Timer className="w-5 h-5 text-indigo-400" />
            <span className="font-semibold text-sm">任务专注计时器</span>
          </div>
          <button type="button" onClick={onClose} className="p-1 rounded-lg hover:bg-white/10">
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-6 text-center space-y-4">
          <div>
            <div className="text-xs text-slate-500">{task.sourceChapter}</div>
            <div className="font-semibold text-base text-slate-900 mt-0.5">{task.taskName}</div>
            <div className="text-xs text-slate-400 mt-0.5">
              预计 {task.estimatedMinutes} 分钟 · 已累计专注 {task.actualMinutes || 0} 分钟
            </div>
          </div>

          <div className="py-5 rounded-2xl bg-indigo-50/70 border border-indigo-100">
            <div className="text-5xl font-mono font-bold text-indigo-700 tracking-wider">
              {displayClock}
            </div>
            <div className="mt-3 flex items-center justify-center gap-3">
              <button
                type="button"
                onClick={() => setRunning((r) => !r)}
                className="px-4 py-1.5 rounded-full bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-medium inline-flex items-center gap-1.5"
              >
                {running ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
                {running ? '暂停计时' : '继续计时'}
              </button>
            </div>
          </div>

          <div className="text-left space-y-3 pt-1">
            <div>
              <label className="block text-xs text-slate-600 mb-1">
                本次上报专注时长（分钟，若未满 1 分钟可手动填演示时长）
              </label>
              <input
                type="number"
                min={1}
                max={240}
                value={mins >= 1 ? mins : manualMinutes}
                onChange={(e) => setManualMinutes(Math.max(1, Number(e.target.value)))}
                className="w-full px-3 py-2 rounded-xl border border-slate-300 text-sm"
              />
            </div>

            <div>
              <label className="block text-xs text-slate-600 mb-1">学习小结（可选）</label>
              <input
                type="text"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                placeholder="例如：掌握了 try-with-resources 与缓冲流区别"
                className="w-full px-3 py-2 rounded-xl border border-slate-300 text-sm"
              />
            </div>

            <label className="flex items-center gap-2 text-xs text-slate-700 cursor-pointer">
              <input
                type="checkbox"
                checked={markDone}
                onChange={(e) => setMarkDone(e.target.checked)}
                className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
              />
              结束专注并顺手将该任务标记为「已完成」
            </label>
          </div>
        </div>

        <div className="px-5 py-3.5 bg-slate-50 border-t border-slate-200 flex justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl border border-slate-300 text-xs text-slate-600 hover:bg-white"
          >
            取消
          </button>
          <button
            type="button"
            onClick={handleSave}
            disabled={submitting}
            className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-medium inline-flex items-center gap-1.5 disabled:opacity-50"
          >
            <Check className="w-4 h-4" />
            保存专注记录（+{effectiveMinutes} 分钟）
          </button>
        </div>
      </div>
    </div>
  );
};
