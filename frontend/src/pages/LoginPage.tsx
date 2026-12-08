import React, { useState } from 'react';
import { Sparkles, BookOpen, ShieldCheck, Calendar, ArrowRight, Loader2 } from 'lucide-react';
import { api, tokenStorage } from '../api/client';
import type { UserVO } from '../types';

interface Props {
  onLoginSuccess: (user: UserVO) => void;
}

export const LoginPage: React.FC<Props> = ({ onLoginSuccess }) => {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [nickname, setNickname] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const res =
        mode === 'login'
          ? await api.auth.login(username, password)
          : await api.auth.register(username, password, nickname);
      tokenStorage.set(res.token);
      onLoginSuccess(res.user);
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setLoading(false);
    }
  };

  const handleDemoLogin = async () => {
    setError(null);
    setLoading(true);
    try {
      const res = await api.auth.demoLogin();
      tokenStorage.set(res.token);
      onLoginSuccess(res.user);
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen flex bg-gradient-to-br from-slate-900 via-indigo-950 to-slate-900 text-white">
      {/* Left hero */}
      <div className="hidden lg:flex lg:w-1/2 flex-col justify-between p-12 border-r border-white/10">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-indigo-500/20 border border-indigo-400/30 flex items-center justify-center">
            <Sparkles className="w-5 h-5 text-indigo-300" />
          </div>
          <div>
            <div className="font-semibold text-lg tracking-tight">MuseAI Study Assistant</div>
            <div className="text-xs text-slate-400">基于 LangChain4j 的个人 AI 学习任务助理</div>
          </div>
        </div>

        <div className="space-y-6 max-w-lg">
          <h1 className="text-4xl font-bold leading-tight tracking-tight">
            把自然语言学习目标，
            <span className="text-indigo-300">变成可核对、可执行</span>的复习日程
          </h1>
          <p className="text-slate-300 text-sm leading-relaxed">
            专为 Java 期末复习打造的 AI 双栏工作台。融合课程大纲出处校验、多轮对话精调、二次确认门禁、智能逾期重排与 RFC 5545 日历导出。
          </p>
          <div className="grid grid-cols-1 gap-3 pt-2">
            <div className="flex items-center gap-3 p-3 rounded-xl bg-white/5 border border-white/10">
              <BookOpen className="w-5 h-5 text-indigo-300 shrink-0" />
              <div className="text-xs text-slate-200">
                <strong className="block text-white">课程资料出处逐条核验</strong>
                Java I/O 解析 13 章大纲 + 规则校验器严控每日时长上限
              </div>
            </div>
            <div className="flex items-center gap-3 p-3 rounded-xl bg-white/5 border border-white/10">
              <ShieldCheck className="w-5 h-5 text-emerald-300 shrink-0" />
              <div className="text-xs text-slate-200">
                <strong className="block text-white">LangChain4j Tool 确认门禁</strong>
                未确认绝不落盘，确认后自动写入本地 schedule.txt 与 MySQL
              </div>
            </div>
            <div className="flex items-center gap-3 p-3 rounded-xl bg-white/5 border border-white/10">
              <Calendar className="w-5 h-5 text-amber-300 shrink-0" />
              <div className="text-xs text-slate-200">
                <strong className="block text-white">智能逾期重排 + 专注计时 + .ics 导出</strong>
                Diff 对比确认重排、番茄钟记录实际用时、一键导入系统日历
              </div>
            </div>
          </div>
        </div>

        <div className="text-xs text-slate-500">
          Java 21 · Spring Boot 3.2.5 · LangChain4j · MyBatis-Plus · React 18
        </div>
      </div>

      {/* Right form */}
      <div className="w-full lg:w-1/2 flex items-center justify-center p-6 sm:p-12">
        <div className="w-full max-w-md bg-white text-slate-900 rounded-2xl shadow-2xl p-8">
          <div className="mb-6">
            <h2 className="text-2xl font-bold text-slate-900">
              {mode === 'login' ? '欢迎回来' : '创建新账号'}
            </h2>
            <p className="text-sm text-slate-500 mt-1">
              {mode === 'login' ? '登录你的个人 AI 学习工作台' : '注册后即可持久化保存你的复习计划'}
            </p>
          </div>

          <button
            type="button"
            onClick={handleDemoLogin}
            disabled={loading}
            className="w-full mb-5 py-3 px-4 rounded-xl bg-gradient-to-r from-indigo-600 to-violet-600 hover:from-indigo-700 hover:to-violet-700 text-white font-medium text-sm flex items-center justify-center gap-2 shadow-md shadow-indigo-500/20 transition disabled:opacity-60"
          >
            {loading ? <Loader2 className="w-4 h-4 animate-spin" /> : <Sparkles className="w-4 h-4" />}
            一键体验演示账号（demo / 123456）
            <ArrowRight className="w-4 h-4" />
          </button>

          <div className="relative flex py-2 items-center mb-5">
            <div className="flex-grow border-t border-slate-200" />
            <span className="shrink mx-3 text-xs text-slate-400">或使用账号密码</span>
            <div className="flex-grow border-t border-slate-200" />
          </div>

          {error && (
            <div className="mb-4 p-3 rounded-lg bg-red-50 border border-red-200 text-xs text-red-600">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">用户名</label>
              <input
                type="text"
                required
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="请输入用户名（至少 3 位）"
                className="w-full px-3.5 py-2.5 rounded-xl border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>

            {mode === 'register' && (
              <div>
                <label className="block text-xs font-medium text-slate-700 mb-1">昵称</label>
                <input
                  type="text"
                  value={nickname}
                  onChange={(e) => setNickname(e.target.value)}
                  placeholder="例如：Java 冲刺同学"
                  className="w-full px-3.5 py-2.5 rounded-xl border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
                />
              </div>
            )}

            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">密码</label>
              <input
                type="password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="请输入密码（至少 6 位）"
                className="w-full px-3.5 py-2.5 rounded-xl border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full py-2.5 px-4 rounded-xl bg-slate-900 hover:bg-slate-800 text-white font-medium text-sm transition disabled:opacity-60"
            >
              {mode === 'login' ? '登录' : '注册并进入工作台'}
            </button>
          </form>

          <div className="mt-5 text-center text-xs text-slate-500">
            {mode === 'login' ? (
              <>
                还没有账号？{' '}
                <button
                  type="button"
                  onClick={() => {
                    setMode('register');
                    setError(null);
                  }}
                  className="text-indigo-600 font-medium hover:underline"
                >
                  立即注册
                </button>
              </>
            ) : (
              <>
                已有账号？{' '}
                <button
                  type="button"
                  onClick={() => {
                    setMode('login');
                    setError(null);
                  }}
                  className="text-indigo-600 font-medium hover:underline"
                >
                  返回登录
                </button>
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
