import React, { useMemo, useState } from 'react';
import {
  Calendar as CalendarIcon,
  List,
  CheckCircle2,
  Circle,
  Clock,
  BookOpen,
  Timer,
  Download,
  RefreshCw,
  AlertTriangle,
} from 'lucide-react';
import type { PlanWithTasksVO, StudyTask } from '../types';

interface Props {
  planData: PlanWithTasksVO | null;
  onToggleTask: (task: StudyTask) => void;
  onStartFocus: (task: StudyTask) => void;
  onOpenChapter: (chapterTitle: string) => void;
  onExportIcs: (planId: number) => void;
  onTriggerReschedule: (planId: number) => void;
  rescheduling: boolean;
}

export const ScheduleBoard: React.FC<Props> = ({
  planData,
  onToggleTask,
  onStartFocus,
  onOpenChapter,
  onExportIcs,
  onTriggerReschedule,
  rescheduling,
}) => {
  const [viewMode, setViewMode] = useState<'list' | 'calendar'>('list');

  const todayStr = useMemo(() => {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
      d.getDate()
    ).padStart(2, '0')}`;
  }, []);

  const groupedByDate = useMemo(() => {
    const map = new Map<string, StudyTask[]>();
    if (!planData?.tasks) return map;
    for (const t of planData.tasks) {
      const list = map.get(t.taskDate) || [];
      list.push(t);
      map.set(t.taskDate, list);
    }
    return map;
  }, [planData]);

  if (!planData?.plan) {
    return (
      <div className="h-full flex flex-col items-center justify-center p-8 text-center text-slate-400">
        <CalendarIcon className="w-12 h-12 mb-3 text-slate-300" />
        <h3 className="text-sm font-semibold text-slate-700">当前尚无已确认的复习日程</h3>
        <p className="text-xs text-slate-500 mt-1 max-w-sm">
          请在左侧与 AI 助理对话生成复习计划草稿，核对时长上限与课程资料出处后点击「确认写入日程」。
        </p>
      </div>
    );
  }

  const { plan, tasks, overdueCount } = planData;

  return (
    <div className="h-full flex flex-col">
      {/* Plan header & toolbar */}
      <div className="px-5 py-3.5 bg-white border-b border-slate-200 flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="font-semibold text-sm text-slate-900">{plan.title}</div>
          <div className="text-xs text-slate-500 mt-0.5">
            目标日期：{plan.examDate} · 工作日 ≤ {plan.weekdayLimitMin}m · 周末 ≤{' '}
            {plan.weekendLimitMin}m · 共 {tasks.length} 项任务
          </div>
        </div>
        <div className="flex items-center gap-2">
          <div className="inline-flex rounded-lg border border-slate-200 bg-slate-50 p-0.5">
            <button
              type="button"
              onClick={() => setViewMode('list')}
              className={`px-2.5 py-1 rounded-md text-xs inline-flex items-center gap-1 transition ${
                viewMode === 'list' ? 'bg-white text-indigo-700 shadow-sm font-medium' : 'text-slate-600'
              }`}
            >
              <List className="w-3.5 h-3.5" />
              列表
            </button>
            <button
              type="button"
              onClick={() => setViewMode('calendar')}
              className={`px-2.5 py-1 rounded-md text-xs inline-flex items-center gap-1 transition ${
                viewMode === 'calendar'
                  ? 'bg-white text-indigo-700 shadow-sm font-medium'
                  : 'text-slate-600'
              }`}
            >
              <CalendarIcon className="w-3.5 h-3.5" />
              日历
            </button>
          </div>

          <button
            type="button"
            onClick={() => onTriggerReschedule(plan.id)}
            disabled={rescheduling}
            className="px-3 py-1.5 rounded-lg border border-indigo-200 bg-indigo-50 hover:bg-indigo-100 text-indigo-700 text-xs font-medium inline-flex items-center gap-1.5 transition disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${rescheduling ? 'animate-spin' : ''}`} />
            智能重排
          </button>

          <button
            type="button"
            onClick={() => onExportIcs(plan.id)}
            className="px-3 py-1.5 rounded-lg bg-slate-900 hover:bg-slate-800 text-white text-xs font-medium inline-flex items-center gap-1.5 transition"
          >
            <Download className="w-3.5 h-3.5" />
            导出日历 (.ics)
          </button>
        </div>
      </div>

      {/* Overdue alert banner */}
      {overdueCount > 0 && (
        <div className="mx-5 mt-4 p-3 rounded-xl bg-rose-50 border border-rose-200 flex items-center justify-between gap-3">
          <div className="flex items-center gap-2 text-xs text-rose-700">
            <AlertTriangle className="w-4 h-4 shrink-0 text-rose-600" />
            <span>
              检测到 <strong>{overdueCount}</strong> 项逾期未完成任务（已完成与未到期任务不提醒）。
            </span>
          </div>
          <button
            type="button"
            onClick={() => onTriggerReschedule(plan.id)}
            disabled={rescheduling}
            className="shrink-0 px-3 py-1 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-medium transition"
          >
            一键智能重排
          </button>
        </div>
      )}

      {/* Body */}
      <div className="flex-1 overflow-y-auto p-5">
        {viewMode === 'list' ? (
          <div className="space-y-4">
            {Array.from(groupedByDate.entries()).map(([date, dayTasks]) => {
              const totalMin = dayTasks.reduce((acc, t) => acc + t.estimatedMinutes, 0);
              const isToday = date === todayStr;
              const isPast = date < todayStr;
              return (
                <div key={date} className="space-y-2">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <span
                        className={`text-xs font-mono font-semibold px-2 py-0.5 rounded-md ${
                          isToday
                            ? 'bg-indigo-600 text-white'
                            : isPast
                            ? 'bg-slate-200 text-slate-700'
                            : 'bg-slate-100 text-slate-700'
                        }`}
                      >
                        {date} {isToday ? '· 今天' : ''}
                      </span>
                    </div>
                    <span className="text-[11px] text-slate-500">当日合计 {totalMin} 分钟</span>
                  </div>

                  <div className="space-y-2">
                    {dayTasks.map((task) => {
                      const isDone = task.status === 'DONE';
                      const isOverdue = !isDone && task.taskDate < todayStr;
                      return (
                        <div
                          key={task.id}
                          className={`p-3.5 rounded-xl border bg-white transition flex items-start gap-3 ${
                            isOverdue
                              ? 'border-rose-300 bg-rose-50/40'
                              : isDone
                              ? 'border-emerald-200 bg-emerald-50/20 opacity-80'
                              : 'border-slate-200 hover:border-indigo-200'
                          }`}
                        >
                          <button
                            type="button"
                            onClick={() => onToggleTask(task)}
                            className="mt-0.5 shrink-0 text-slate-400 hover:text-indigo-600 transition"
                            title={isDone ? '标记为待完成' : '标记为已完成'}
                          >
                            {isDone ? (
                              <CheckCircle2 className="w-5 h-5 text-emerald-500" />
                            ) : (
                              <Circle className="w-5 h-5" />
                            )}
                          </button>

                          <div className="flex-1 min-w-0">
                            <div className="flex items-center gap-2 flex-wrap">
                              <span
                                className={`text-sm font-medium ${
                                  isDone ? 'line-through text-slate-400' : 'text-slate-900'
                                }`}
                              >
                                {task.taskName}
                              </span>
                              {isOverdue && (
                                <span className="px-1.5 py-0.5 rounded bg-rose-100 text-rose-700 text-[10px] font-semibold">
                                  已逾期
                                </span>
                              )}
                            </div>

                            <div className="mt-1.5 flex items-center gap-2 flex-wrap text-xs text-slate-500">
                              <span className="inline-flex items-center gap-1">
                                <Clock className="w-3.5 h-3.5 text-slate-400" />
                                预计 {task.estimatedMinutes}m
                                {task.actualMinutes > 0 && (
                                  <span className="text-emerald-600 font-medium">
                                    （已专注 {task.actualMinutes}m）
                                  </span>
                                )}
                              </span>
                              <button
                                type="button"
                                onClick={() => onOpenChapter(task.sourceChapter)}
                                className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-indigo-50 text-indigo-700 hover:bg-indigo-100 text-[11px] transition"
                              >
                                <BookOpen className="w-3 h-3" />
                                {task.sourceChapter}
                              </button>
                            </div>
                            <div className="mt-1 text-[11px] text-slate-500">{task.sourceDetail}</div>
                          </div>

                          {!isDone && (
                            <button
                              type="button"
                              onClick={() => onStartFocus(task)}
                              className="shrink-0 px-2.5 py-1.5 rounded-lg border border-slate-200 hover:border-indigo-300 hover:bg-indigo-50 text-xs text-slate-700 hover:text-indigo-700 inline-flex items-center gap-1 transition"
                            >
                              <Timer className="w-3.5 h-3.5" />
                              专注
                            </button>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          /* Calendar Grid View */
          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
            {Array.from(groupedByDate.entries()).map(([date, dayTasks]) => {
              const totalMin = dayTasks.reduce((acc, t) => acc + t.estimatedMinutes, 0);
              const isToday = date === todayStr;
              return (
                <div
                  key={date}
                  className={`rounded-2xl border p-3.5 bg-white flex flex-col gap-2 ${
                    isToday ? 'border-indigo-400 ring-2 ring-indigo-100' : 'border-slate-200'
                  }`}
                >
                  <div className="flex items-center justify-between border-b border-slate-100 pb-2">
                    <span className="font-mono text-xs font-semibold text-slate-800">
                      {date} {isToday ? '(今天)' : ''}
                    </span>
                    <span className="text-[11px] text-indigo-600 font-medium">{totalMin}m</span>
                  </div>
                  <div className="space-y-1.5">
                    {dayTasks.map((task) => {
                      const isDone = task.status === 'DONE';
                      const isOverdue = !isDone && task.taskDate < todayStr;
                      return (
                        <div
                          key={task.id}
                          onClick={() => onToggleTask(task)}
                          className={`p-2 rounded-lg text-xs cursor-pointer border transition ${
                            isOverdue
                              ? 'bg-rose-50 border-rose-200 text-rose-800'
                              : isDone
                              ? 'bg-emerald-50/50 border-emerald-200 text-slate-400 line-through'
                              : 'bg-slate-50 border-slate-200 hover:border-indigo-300 text-slate-800'
                          }`}
                        >
                          <div className="font-medium truncate">{task.taskName}</div>
                          <div className="text-[10px] text-slate-500 mt-0.5 flex justify-between">
                            <span className="truncate">{task.sourceChapter}</span>
                            <span>{task.estimatedMinutes}m</span>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};
