import React, { useEffect, useState } from 'react';
import { Loader2 } from 'lucide-react';
import { api, tokenStorage } from './api/client';
import type { UserVO } from './types';
import { LoginPage } from './pages/LoginPage';
import { WorkspacePage } from './pages/WorkspacePage';

export default function App() {
  const [user, setUser] = useState<UserVO | null>(null);
  const [checking, setChecking] = useState(true);

  useEffect(() => {
    const onUnauthorized = () => setUser(null);
    window.addEventListener('auth-unauthorized', onUnauthorized);

    const token = tokenStorage.get();
    if (!token) {
      setChecking(false);
      return () => window.removeEventListener('auth-unauthorized', onUnauthorized);
    }

    api.auth
      .me()
      .then((u) => setUser(u))
      .catch(() => {
        tokenStorage.clear();
        setUser(null);
      })
      .finally(() => setChecking(false));

    return () => window.removeEventListener('auth-unauthorized', onUnauthorized);
  }, []);

  if (checking) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-50 text-slate-500 gap-2 text-sm">
        <Loader2 className="w-5 h-5 animate-spin text-indigo-600" />
        正在恢复学习工作台状态...
      </div>
    );
  }

  if (!user) {
    return <LoginPage onLoginSuccess={setUser} />;
  }

  return <WorkspacePage user={user} onLogout={() => setUser(null)} />;
}
