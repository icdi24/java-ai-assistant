export interface ApiResult<T> {
  code: number;
  msg: string;
  data: T;
}

export interface UserVO {
  id: number;
  username: string;
  nickname: string;
}

export interface AuthResponse {
  token: string;
  user: UserVO;
}

export interface ParsedContext {
  goalSummary?: string;
  examDate?: string;
  weekdayLimitMin?: number;
  weekendLimitMin?: number;
  notes?: string;
}

export interface TaskDraftItem {
  taskId?: number;
  taskName: string;
  taskDate: string;
  estimatedMinutes: number;
  sourceChapter: string;
  sourceDetail: string;
  changed?: boolean;
}

export interface RescheduleDiffItem {
  taskId?: number;
  taskName: string;
  beforeDate: string;
  afterDate: string;
  beforeMinutes: number;
  afterMinutes: number;
  sourceChapter: string;
  reason: string;
}

export interface PlanDraftPayload {
  title: string;
  goalSummary: string;
  examDate: string;
  weekdayLimitMin: number;
  weekendLimitMin: number;
  materialName: string;
  tasks: TaskDraftItem[];
  dailyTotals?: Record<string, number>;
  validationWarnings?: string[];
  rescheduleDiffs?: RescheduleDiffItem[];
}

export interface PlanDraftVO {
  id: number;
  sessionId?: number;
  draftType: 'NEW_PLAN' | 'RESCHEDULE';
  targetPlanId?: number;
  payload: PlanDraftPayload;
  validationPassed: boolean;
  confirmationStatus: 'DRAFT' | 'CONFIRMED' | 'DISCARDED';
  confirmedAt?: string;
}

export interface ChatMessageItem {
  role: 'user' | 'assistant';
  content: string;
}

export interface ChatSessionVO {
  id: number;
  title: string;
  parsedContext?: ParsedContext;
  activeDraftId?: number;
  activeDraft?: PlanDraftVO;
  messages: ChatMessageItem[];
  updatedAt?: string;
}

export interface ChatMessageResponse {
  sessionId?: number;
  reply: string;
  intent: string;
  missingFields: string[];
  draft?: PlanDraftVO;
  planUpdated: boolean;
}

export interface StudyPlan {
  id: number;
  userId: number;
  title: string;
  goalSummary: string;
  examDate: string;
  weekdayLimitMin: number;
  weekendLimitMin: number;
  materialName: string;
  status: string;
  confirmedAt: string;
}

export interface StudyTask {
  id: number;
  planId: number;
  userId: number;
  taskName: string;
  taskDate: string;
  estimatedMinutes: number;
  actualMinutes: number;
  sourceChapter: string;
  sourceDetail: string;
  status: 'PENDING' | 'DONE';
  completedAt?: string;
  sortOrder?: number;
}

export interface PlanWithTasksVO {
  plan?: StudyPlan;
  tasks: StudyTask[];
  overdueCount: number;
}

export interface CourseChapter {
  chapterNumber: number;
  chapterLabel: string;
  chapterTitle: string;
  fullTitle: string;
  points: string[];
  startLine: number;
  endLine: number;
}

export interface CourseDocument {
  fileName: string;
  title: string;
  totalChars: number;
  largeDocument: boolean;
  chapters: CourseChapter[];
}

export interface ChapterProgressVO {
  chapterNumber: number;
  chapterTitle: string;
  totalTasks: number;
  doneTasks: number;
  estimatedMinutes: number;
  actualMinutes: number;
  completionRate: number;
}

export interface DailyMinutesVO {
  date: string;
  estimatedMinutes: number;
  actualMinutes: number;
}

export interface DashboardSummaryVO {
  hasActivePlan: boolean;
  planTitle?: string;
  examDate?: string;
  totalTasks: number;
  doneTasks: number;
  pendingTasks: number;
  overdueTasks: number;
  completionRate: number;
  totalEstimatedMinutes: number;
  totalActualMinutes: number;
  chapterProgress: ChapterProgressVO[];
  dailyMinutes: DailyMinutesVO[];
}
