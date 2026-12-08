import React from 'react';
import { BarChart3, CheckCircle2, AlertTriangle, Clock, BookOpen } from 'lucide-react';
import type { DashboardSummaryVO } from '../types';

interface Props {
  summary: DashboardSummaryVO | null;
  onOpenChapter: (chapterTitle: string) => void;
}

export const DashboardPanel: React.FC<Props> = ({ summary, onOpenChapter }) => {
  if (!summary || !summary.hasActivePlan) {
    return (
      <div className="h-full flex flex-col items-center justify-center text-slate-400 p-8 text-center">
        <BarChart3 className="w-12 h-12 mb-3 text-slate-300" />
        <p className="text-sm font-medium text-slate-600">暂无已确认的学习计划统计</p>
        <p className="text-xs mt-1">在左侧对话生成并确认学习计划后，这里将实时展示章节进度与专注用时分析。</p>
      </div>
    );
  }

  const maxDaily = Math.max(
    45,
    ...summary.dailyMinutes.map((d) => Math.max(d.estimatedMinutes, d.actualMinutes))
  );

  return (
    <div className="p-5 space-y-6 overflow-y-auto h-full">
      {/* KPI cards */}
      <div className="grid grid-cols-2 xl:grid-cols-4 gap-3">
        <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
          <div className="text-xs text-slate-500 flex items-center gap-1.5">
            <CheckCircle2 className="w-4 h-4 text-emerald-500" />
            总体完成率
          </div>
          <div className="text-2xl font-bold text-slate-900 mt-1">{summary.completionRate}%</div>
          <div className="text-[11px] text-slate-400 mt-0.5">
            已完成 {summary.doneTasks} / {summary.totalTasks} 项任务
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
          <div className="text-xs text-slate-500 flex items-center gap-1.5">
            <AlertTriangle className="w-4 h-4 text-rose-500" />
            逾期未完成
          </div>
          <div
            className={`text-2xl font-bold mt-1 ${
              summary.overdueTasks > 0 ? 'text-rose-600' : 'text-emerald-600'
            }`}
          >
            {summary.overdueTasks}
          </div>
          <div className="text-[11px] text-slate-400 mt-0.5">
            目标考试日：{summary.examDate}
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
          <div className="text-xs text-slate-500 flex items-center gap-1.5">
            <Clock className="w-4 h-4 text-indigo-500" />
            预计总投入
          </div>
          <div className="text-2xl font-bold text-slate-900 mt-1">
            {summary.totalEstimatedMinutes}
            <span className="text-xs font-normal text-slate-400 ml-1">分钟</span>
          </div>
          <div className="text-[11px] text-slate-400 mt-0.5">约 {(summary.totalEstimatedMinutes / 60).toFixed(1)} 小时</div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
          <div className="text-xs text-slate-500 flex items-center gap-1.5">
            <Clock className="w-4 h-4 text-violet-500" />
            实际专注累计
          </div>
          <div className="text-2xl font-bold text-violet-700 mt-1">
            {summary.totalActualMinutes}
            <span className="text-xs font-normal text-slate-400 ml-1">分钟</span>
          </div>
          <div className="text-[11px] text-slate-400 mt-0.5">来自任务专注计时器记录</div>
        </div>
      </div>

      {/* Daily Estimated vs Actual */}
      <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
        <div className="flex items-center justify-between mb-3">
          <h4 className="text-sm font-semibold text-slate-800">每日预计用时 vs 实际专注用时</h4>
          <div className="flex items-center gap-3 text-[11px] text-slate-500">
            <span className="inline-flex items-center gap-1">
              <span className="w-2.5 h-2.5 rounded-sm bg-indigo-400 inline-block" /> 预计用时
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="w-2.5 h-2.5 rounded-sm bg-emerald-500 inline-block" /> 实际专注
            </span>
          </div>
        </div>
        <div className="space-y-2.5">
          {summary.dailyMinutes.map((d) => (
            <div key={d.date} className="grid grid-cols-12 items-center gap-2 text-xs">
              <div className="col-span-3 font-mono text-slate-600">{d.date}</div>
              <div className="col-span-7 space-y-1">
                <div className="h-2.5 bg-slate-100 rounded-full overflow-hidden">
                  <div
                    className="h-full bg-indigo-400 rounded-full transition-all"
                    style={{ width: `${Math.min(100, (d.estimatedMinutes / maxDaily) * 100)}%` }}
                  />
                </div>
                <div className="h-2.5 bg-slate-100 rounded-full overflow-hidden">
                  <div
                    className="h-full bg-emerald-500 rounded-full transition-all"
                    style={{ width: `${Math.min(100, (d.actualMinutes / maxDaily) * 100)}%` }}
                  />
                </div>
              </div>
              <div className="col-span-2 text-right text-[11px] text-slate-500">
                {d.estimatedMinutes}m / {d.actualMinutes}m
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* 13 Chapters coverage */}
      <div className="p-4 rounded-2xl bg-white border border-slate-200 shadow-sm">
        <h4 className="text-sm font-semibold text-slate-800 mb-3 flex items-center gap-1.5">
          <BookOpen className="w-4 h-4 text-indigo-600" />
          课程资料各章节复习进度（点击章节可对照原文）
        </h4>
        <div className="space-y-2.5">
          {summary.chapterProgress.map((ch) => (
            <div key={ch.chapterNumber} className="space-y-1">
              <div className="flex items-center justify-between text-xs">
                <button
                  type="button"
                  onClick={() => onOpenChapter(ch.chapterTitle)}
                  className="font-medium text-slate-700 hover:text-indigo-600 transition text-left"
                >
                  {ch.chapterTitle}
                </button>
                <span className="text-[11px] text-slate-500">
                  {ch.totalTasks > 0
                    ? `${ch.doneTasks}/${ch.totalTasks} 项 (${ch.completionRate}%)`
                    : '暂未排入'}
                </span>
              </div>
              <div className="h-2 bg-slate-100 rounded-full overflow-hidden">
                <div
                  className={`h-full rounded-full transition-all ${
                    ch.totalTasks === 0
                      ? 'bg-slate-200'
                      : ch.completionRate === 100
                      ? 'bg-emerald-500'
                      : 'bg-indigo-500'
                  }`}
                  style={{ width: `${ch.totalTasks === 0 ? 0 : Math.max(8, ch.completionRate)}%` }}
                />
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
