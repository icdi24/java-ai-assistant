import axios from 'axios';
import type {
  ApiResult,
  AuthResponse,
  ChatMessageResponse,
  ChatSessionVO,
  CourseDocument,
  DashboardSummaryVO,
  PlanDraftVO,
  PlanWithTasksVO,
  StudyTask,
  UserVO,
} from '../types';

const TOKEN_KEY = 'ai_assistant_token';

export const tokenStorage = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

const http = axios.create({
  baseURL: '/api',
  timeout: 120000,
});

http.interceptors.request.use((config) => {
  const token = tokenStorage.get();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

http.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob') {
      return response;
    }
    const body = response.data as ApiResult<unknown>;
    if (body && typeof body.code === 'number' && body.code !== 200) {
      return Promise.reject(new Error(body.msg || '请求失败'));
    }
    return response;
  },
  (error) => {
    if (error.response?.status === 401) {
      tokenStorage.clear();
      if (window.location.pathname !== '/login') {
        window.dispatchEvent(new Event('auth-unauthorized'));
      }
    }
    const msg = error.response?.data?.msg || error.message || '网络请求异常';
    return Promise.reject(new Error(msg));
  }
);

async function unwrap<T>(promise: Promise<{ data: ApiResult<T> }>): Promise<T> {
  const res = await promise;
  return res.data.data;
}

export const api = {
  auth: {
    register: (username: string, password: string, nickname?: string) =>
      unwrap<AuthResponse>(http.post('/auth/register', { username, password, nickname })),
    login: (username: string, password: string) =>
      unwrap<AuthResponse>(http.post('/auth/login', { username, password })),
    demoLogin: () => unwrap<AuthResponse>(http.post('/auth/demo-login')),
    me: () => unwrap<UserVO>(http.get('/auth/me')),
  },
  chat: {
    listSessions: () => unwrap<ChatSessionVO[]>(http.get('/chat/sessions')),
    createSession: (title?: string) => unwrap<ChatSessionVO>(http.post('/chat/sessions', { title })),
    getSession: (id: number) => unwrap<ChatSessionVO>(http.get(`/chat/sessions/${id}`)),
    sendMessage: (sessionId: number, message: string) =>
      unwrap<ChatMessageResponse>(http.post(`/chat/sessions/${sessionId}/messages`, { message })),
  },
  drafts: {
    confirm: (draftId: number) => unwrap<ChatMessageResponse>(http.post(`/drafts/${draftId}/confirm`)),
    discard: (draftId: number) => unwrap<void>(http.post(`/drafts/${draftId}/discard`)),
  },
  plans: {
    getActive: () => unwrap<PlanWithTasksVO>(http.get('/plans/active')),
    previewReschedule: (planId: number, sessionId?: number) =>
      unwrap<PlanDraftVO>(
        http.post(`/plans/${planId}/reschedule/preview`, null, {
          params: sessionId ? { sessionId } : undefined,
        })
      ),
  },
  tasks: {
    updateStatus: (taskId: number, status: 'PENDING' | 'DONE') =>
      unwrap<StudyTask>(http.patch(`/tasks/${taskId}/status`, { status })),
    getOverdue: () => unwrap<StudyTask[]>(http.get('/tasks/overdue')),
    recordFocus: (taskId: number, durationMinutes: number, note?: string, markTaskDone?: boolean) =>
      unwrap<StudyTask>(
        http.post(`/tasks/${taskId}/focus-records`, { durationMinutes, note, markTaskDone })
      ),
  },
  dashboard: {
    summary: () => unwrap<DashboardSummaryVO>(http.get('/dashboard/summary')),
  },
  materials: {
    current: () => unwrap<CourseDocument>(http.get('/materials/current')),
  },
  export: {
    downloadIcs: async (planId: number) => {
      const res = await http.get(`/export/plans/${planId}/ics`, { responseType: 'blob' });
      const blob = new Blob([res.data], { type: 'text/calendar;charset=utf-8' });
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `study-plan-${planId}.ics`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
    },
    scheduleText: () => unwrap<{ content: string }>(http.get('/export/schedule-text')),
  },
  auditLogs: {
    list: (limit = 120) => unwrap<string[]>(http.get('/audit-logs', { params: { limit } })),
  },
};
