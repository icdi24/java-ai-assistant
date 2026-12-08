import React, { useEffect, useState } from 'react';
import { X, FileText, ShieldCheck, RefreshCw } from 'lucide-react';
import { api } from '../api/client';

interface Props {
  open: boolean;
  onClose: () => void;
}

export const AuditLogDrawer: React.FC<Props> = ({ open, onClose }) => {
  const [tab, setTab] = useState<'audit' | 'schedule'>('audit');
  const [logs, setLogs] = useState<string[]>([]);
  const [scheduleText, setScheduleText] = useState('');
  const [loading, setLoading] = useState(false);

  const loadData = async () => {
    setLoading(true);
    try {
      const [logLines, sched] = await Promise.all([
        api.auditLogs.list(150),
        api.export.scheduleText(),
      ]);
      setLogs(logLines);
      setScheduleText(sched.content || '');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (open) {
      loadData();
    }
  }, [open]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-slate-900/40 backdrop-blur-xs">
      <div className="w-full max-w-2xl bg-white h-full shadow-2xl flex flex-col">
        <div className="px-5 py-4 border-b border-slate-200 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <ShieldCheck className="w-5 h-5 text-emerald-600" />
            <div>
              <h3 className="font-semibold text-sm text-slate-900">本地文件实时核验抽屉</h3>
              <p className="text-[11px] text-slate-500">
                实时读取 ./data/logs/assistant-audit.txt（已脱敏）与 ./data/schedules/schedule.txt
              </p>
            </div>
          </div>
          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={loadData}
              className="p-1.5 rounded-lg hover:bg-slate-100 text-slate-600"
              title="刷新"
            >
              <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
            </button>
            <button type="button" onClick={onClose} className="p-1.5 rounded-lg hover:bg-slate-100">
              <X className="w-4 h-4 text-slate-500" />
            </button>
          </div>
        </div>

        <div className="px-5 pt-3 border-b border-slate-200 flex gap-4">
          <button
            type="button"
            onClick={() => setTab('audit')}
            className={`pb-2.5 text-xs font-medium border-b-2 transition ${
              tab === 'audit'
                ? 'border-indigo-600 text-indigo-700'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            审计日志 (assistant-audit.txt)
          </button>
          <button
            type="button"
            onClick={() => setTab('schedule')}
            className={`pb-2.5 text-xs font-medium border-b-2 transition inline-flex items-center gap-1 ${
              tab === 'schedule'
                ? 'border-indigo-600 text-indigo-700'
                : 'border-transparent text-slate-500 hover:text-slate-800'
            }`}
          >
            <FileText className="w-3.5 h-3.5" />
            本地日程 (schedule.txt)
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-4 bg-slate-950 text-slate-100 font-mono text-xs">
          {tab === 'audit' ? (
            logs.length === 0 ? (
              <div className="text-slate-500 text-center py-10">暂无审计日志记录</div>
            ) : (
              <div className="space-y-1.5">
                {logs.map((line, i) => (
                  <div key={i} className="leading-relaxed break-all text-slate-200">
                    {line}
                  </div>
                ))}
              </div>
            )
          ) : scheduleText ? (
            <pre className="whitespace-pre-wrap leading-relaxed text-emerald-200">{scheduleText}</pre>
          ) : (
            <div className="text-slate-500 text-center py-10">
              本地 schedule.txt 尚未生成（请先在左侧确认计划草稿）
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
