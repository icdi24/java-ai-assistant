import React, { useCallback, useEffect, useState } from 'react';
import {
  Sparkles,
  Calendar,
  BarChart3,
  BookOpen,
  FileText,
  LogOut,
  User as UserIcon,
} from 'lucide-react';
import { api, tokenStorage } from '../api/client';
import type {
  ChatSessionVO,
  CourseDocument,
  DashboardSummaryVO,
  PlanDraftVO,
  PlanWithTasksVO,
  StudyTask,
  UserVO,
} from '../types';
import { ChatPanel } from '../components/ChatPanel';
import { ScheduleBoard } from '../components/ScheduleBoard';
import { DashboardPanel } from '../components/DashboardPanel';
import { MaterialViewerDrawer } from '../components/MaterialViewerDrawer';
import { AuditLogDrawer } from '../components/AuditLogDrawer';
import { RescheduleDiffModal } from '../components/RescheduleDiffModal';
import { FocusTimerWidget } from '../components/FocusTimerWidget';

interface Props {
  user: UserVO;
  onLogout: () => void;
}

export const WorkspacePage: React.FC<Props> = ({ user, onLogout }) => {
  const [rightTab, setRightTab] = useState<'schedule' | 'dashboard'>('schedule');
  const [sessions, setSessions] = useState<ChatSessionVO[]>([]);
  const [activeSession, setActiveSession] = useState<ChatSessionVO | null>(null);
  const [activeDraft, setActiveDraft] = useState<PlanDraftVO | null>(null);
  const [planData, setPlanData] = useState<PlanWithTasksVO | null>(null);
  const [dashboard, setDashboard] = useState<DashboardSummaryVO | null>(null);
  const [material, setMaterial] = useState<CourseDocument | null>(null);

  const [sending, setSending] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [rescheduling, setRescheduling] = useState(false);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; msg: string } | null>(null);

  const [materialOpen, setMaterialOpen] = useState(false);
  const [highlightChapter, setHighlightChapter] = useState<string | null>(null);
  const [auditOpen, setAuditOpen] = useState(false);
  const [rescheduleModalDraft, setRescheduleModalDraft] = useState<PlanDraftVO | null>(null);
  const [focusTask, setFocusTask] = useState<StudyTask | null>(null);

  const showToast = useCallback((type: 'success' | 'error', msg: string) => {
    setToast({ type, msg });
    window.setTimeout(() => setToast(null), 4000);
  }, []);

  const refreshPlanAndDashboard = useCallback(async () => {
    const [p, d] = await Promise.all([api.plans.getActive(), api.dashboard.summary()]);
    setPlanData(p);
    setDashboard(d);
  }, []);

  const loadInitialData = useCallback(async () => {
    try {
      const [sessionList, mat] = await Promise.all([
        api.chat.listSessions(),
        api.materials.current(),
      ]);
      setMaterial(mat);

      let currentList = sessionList;
      if (currentList.length === 0) {
        const created = await api.chat.createSession('Java 期末复习规划');
        currentList = [created];
      }
      setSessions(currentList);
      setActiveSession(currentList[0]);
      setActiveDraft(currentList[0].activeDraft || null);

      await refreshPlanAndDashboard();
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  }, [refreshPlanAndDashboard, showToast]);

  useEffect(() => {
    loadInitialData();
  }, [loadInitialData]);

  const handleSelectSession = async (sessionId: number) => {
    try {
      const detail = await api.chat.getSession(sessionId);
      setActiveSession(detail);
      setActiveDraft(detail.activeDraft || null);
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  };

  const handleNewSession = async () => {
    try {
      const created = await api.chat.createSession('新的学习规划对话');
      setSessions((prev) => [created, ...prev]);
      setActiveSession(created);
      setActiveDraft(null);
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  };

  const handleSendMessage = async (text: string) => {
    if (!activeSession) return;
    setSending(true);
    // Optimistically show user message
    const optimistic: ChatSessionVO = {
      ...activeSession,
      messages: [...activeSession.messages, { role: 'user', content: text }],
    };
    setActiveSession(optimistic);

    try {
      const res = await api.chat.sendMessage(activeSession.id, text);
      const updated = await api.chat.getSession(activeSession.id);
      setActiveSession(updated);
      setSessions((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
      setActiveDraft(res.draft || updated.activeDraft || null);
      if (res.planUpdated) {
        await refreshPlanAndDashboard();
        showToast('success', '已通过确认门禁并写入本地日程与数据库！');
      }
    } catch (err) {
      showToast('error', (err as Error).message);
      const reloaded = await api.chat.getSession(activeSession.id);
      setActiveSession(reloaded);
    } finally {
      setSending(false);
    }
  };

  const handleConfirmDraft = async (draftId: number) => {
    setConfirming(true);
    try {
      const res = await api.drafts.confirm(draftId);
      setActiveDraft(null);
      setRescheduleModalDraft(null);
      await refreshPlanAndDashboard();
      if (activeSession) {
        const reloaded = await api.chat.getSession(activeSession.id);
        setActiveSession(reloaded);
      }
      showToast('success', res.reply || '计划已确认并写入 schedule.txt');
    } catch (err) {
      showToast('error', (err as Error).message);
    } finally {
      setConfirming(false);
    }
  };

  const handleDiscardDraft = async (draftId: number) => {
    try {
      await api.drafts.discard(draftId);
      setActiveDraft(null);
      setRescheduleModalDraft(null);
      showToast('success', '已放弃该草稿提案，原计划未受影响');
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  };

  const handleToggleTask = async (task: StudyTask) => {
    const nextStatus = task.status === 'DONE' ? 'PENDING' : 'DONE';
    try {
      await api.tasks.updateStatus(task.id, nextStatus);
      await refreshPlanAndDashboard();
      showToast('success', nextStatus === 'DONE' ? `已完成「${task.taskName}」` : '已恢复为待完成');
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  };

  const handleTriggerReschedule = async (planId: number) => {
    setRescheduling(true);
    try {
      const draft = await api.plans.previewReschedule(planId, activeSession?.id);
      setRescheduleModalDraft(draft);
    } catch (err) {
      showToast('error', (err as Error).message);
    } finally {
      setRescheduling(false);
    }
  };

  const handleExportIcs = async (planId: number) => {
    try {
      await api.export.downloadIcs(planId);
      showToast('success', '已生成并开始下载标准 .ics 日历文件');
    } catch (err) {
      showToast('error', (err as Error).message);
    }
  };

  const handleFocusSubmit = async (
    taskId: number,
    minutes: number,
    note: string,
    markDone: boolean
  ) => {
    await api.tasks.recordFocus(taskId, minutes, note, markDone);
    await refreshPlanAndDashboard();
    showToast('success', `已记录专注 ${minutes} 分钟！`);
  };

  const handleOpenChapter = (chapterTitle: string) => {
    setHighlightChapter(chapterTitle);
    setMaterialOpen(true);
  };

  const handleLogoutClick = () => {
    tokenStorage.clear();
    onLogout();
  };

  return (
    <div className="h-screen flex flex-col bg-slate-50 overflow-hidden">
      {/* Top Navbar */}
      <header className="h-14 px-5 bg-white border-b border-slate-200 flex items-center justify-between shrink-0">
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-xl bg-indigo-600 text-white flex items-center justify-center shadow-xs">
            <Sparkles className="w-4 h-4" />
          </div>
          <div>
            <div className="font-bold text-sm text-slate-900 leading-tight">
              MuseAI · 个人 AI 学习任务助理
            </div>
            <div className="text-[11px] text-slate-500">
              LangChain4j · 课程出处校验 · 确认门禁 · 智能重排
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => {
              setHighlightChapter(null);
              setMaterialOpen(true);
            }}
            className="px-3 py-1.5 rounded-lg border border-slate-200 hover:bg-slate-50 text-xs text-slate-700 inline-flex items-center gap-1.5 transition"
          >
            <BookOpen className="w-3.5 h-3.5 text-indigo-600" />
            课程资料大纲
          </button>

          <button
            type="button"
            onClick={() => setAuditOpen(true)}
            className="px-3 py-1.5 rounded-lg border border-slate-200 hover:bg-slate-50 text-xs text-slate-700 inline-flex items-center gap-1.5 transition"
          >
            <FileText className="w-3.5 h-3.5 text-emerald-600" />
            审计日志 / schedule.txt
          </button>

          <div className="h-5 w-px bg-slate-200 mx-1" />

          <div className="flex items-center gap-1.5 text-xs text-slate-600 px-2">
            <UserIcon className="w-3.5 h-3.5 text-slate-400" />
            <span className="font-medium">{user.nickname || user.username}</span>
          </div>

          <button
            type="button"
            onClick={handleLogoutClick}
            className="p-1.5 rounded-lg text-slate-400 hover:text-rose-600 hover:bg-rose-50 transition"
            title="退出登录"
          >
            <LogOut className="w-4 h-4" />
          </button>
        </div>
      </header>

      {/* Toast */}
      {toast && (
        <div
          className={`fixed top-16 right-5 z-50 px-4 py-2.5 rounded-xl shadow-lg text-xs font-medium border ${
            toast.type === 'success'
              ? 'bg-emerald-50 border-emerald-200 text-emerald-800'
              : 'bg-rose-50 border-rose-200 text-rose-800'
          }`}
        >
          {toast.msg}
        </div>
      )}

      {/* Main Dual-Column Muse Workbench */}
      <main className="flex-1 grid grid-cols-1 lg:grid-cols-12 min-h-0">
        {/* Left Column: AI Chat & Draft Gate (5 cols) */}
        <section className="lg:col-span-5 min-h-0 flex flex-col">
          <ChatPanel
            sessions={sessions}
            activeSession={activeSession}
            activeDraft={activeDraft}
            sending={sending}
            confirming={confirming}
            onSelectSession={handleSelectSession}
            onNewSession={handleNewSession}
            onSendMessage={handleSendMessage}
            onConfirmDraft={handleConfirmDraft}
            onDiscardDraft={handleDiscardDraft}
            onOpenChapter={handleOpenChapter}
          />
        </section>

        {/* Right Column: Schedule & Dashboard (7 cols) */}
        <section className="lg:col-span-7 min-h-0 flex flex-col bg-slate-50">
          <div className="px-5 pt-3 bg-white border-b border-slate-200 flex items-center gap-5 shrink-0">
            <button
              type="button"
              onClick={() => setRightTab('schedule')}
              className={`pb-2.5 text-xs font-semibold border-b-2 inline-flex items-center gap-1.5 transition ${
                rightTab === 'schedule'
                  ? 'border-indigo-600 text-indigo-700'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <Calendar className="w-4 h-4" />
              学习日程工作台
            </button>
            <button
              type="button"
              onClick={() => setRightTab('dashboard')}
              className={`pb-2.5 text-xs font-semibold border-b-2 inline-flex items-center gap-1.5 transition ${
                rightTab === 'dashboard'
                  ? 'border-indigo-600 text-indigo-700'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <BarChart3 className="w-4 h-4" />
              可视化学习仪表盘
            </button>
          </div>

          <div className="flex-1 min-h-0">
            {rightTab === 'schedule' ? (
              <ScheduleBoard
                planData={planData}
                onToggleTask={handleToggleTask}
                onStartFocus={setFocusTask}
                onOpenChapter={handleOpenChapter}
                onExportIcs={handleExportIcs}
                onTriggerReschedule={handleTriggerReschedule}
                rescheduling={rescheduling}
              />
            ) : (
              <DashboardPanel summary={dashboard} onOpenChapter={handleOpenChapter} />
            )}
          </div>
        </section>
      </main>

      {/* Drawers & Modals */}
      <MaterialViewerDrawer
        open={materialOpen}
        material={material}
        highlightChapter={highlightChapter}
        onClose={() => setMaterialOpen(false)}
      />

      <AuditLogDrawer open={auditOpen} onClose={() => setAuditOpen(false)} />

      <RescheduleDiffModal
        draft={rescheduleModalDraft}
        confirming={confirming}
        onConfirm={handleConfirmDraft}
        onDiscard={handleDiscardDraft}
        onClose={() => setRescheduleModalDraft(null)}
      />

      <FocusTimerWidget
        task={focusTask}
        onSubmit={handleFocusSubmit}
        onClose={() => setFocusTask(null)}
      />
    </div>
  );
};
