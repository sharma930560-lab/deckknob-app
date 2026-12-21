import { Suspense, lazy, useEffect } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './auth/ProtectedRoute';
import { ErrorBoundary } from './components/ErrorBoundary';
import { IntroSplash } from './components/IntroSplash';
import { ENDPOINTS } from './api/endpoints';
import { ToastProvider } from './contexts/ToastContext';
import { AppShell } from './layouts/AppShell';
import { useAuthStore } from './stores/authStore';

const AuthPage = lazy(() => import('./pages/AuthPage'));
const FeedPage = lazy(() => import('./pages/FeedPage'));
const ExplorePage = lazy(() => import('./pages/ExplorePage'));
const KlypsPage = lazy(() => import('./pages/KlypsPage'));
const EventsPage = lazy(() => import('./pages/EventsPage'));
const MusicStudioPage = lazy(() => import('./pages/MusicStudioPage'));
const MessagesPage = lazy(() => import('./pages/MessagesPage'));
const NotificationsPage = lazy(() => import('./pages/NotificationsPage'));
const ProfilePage = lazy(() => import('./pages/ProfilePage'));
const SettingsPage = lazy(() => import('./pages/SettingsPage'));
const AdminPage = lazy(() => import('./pages/AdminPage'));

function RouteLoader() {
  return (
    <div className="flex min-h-[60dvh] items-center justify-center">
      <div className="h-9 w-9 animate-spin rounded-full border-2 border-[#24242D] border-t-[#DFE104]" />
    </div>
  );
}

export function App() {
  const initAuth = useAuthStore((s) => s.init);

  useEffect(() => {
    // Silent warm-up ping so Render Free backend is already awake before opening Music Studio
    fetch(ENDPOINTS.health).catch(() => undefined);
    return initAuth();
  }, [initAuth]);

  return (
    <ErrorBoundary>
      <IntroSplash />
      <ToastProvider>
        <BrowserRouter>
          <Suspense fallback={<RouteLoader />}>
            <Routes>
              <Route path="/auth" element={<AuthPage />} />
              <Route path="/login" element={<AuthPage />} />
              <Route path="/register" element={<AuthPage />} />
              <Route
                element={
                  <ProtectedRoute>
                    <AppShell />
                  </ProtectedRoute>
                }
              >
                <Route index element={<FeedPage />} />
                <Route path="explore" element={<ExplorePage />} />
                <Route path="klyps" element={<KlypsPage />} />
                <Route path="events" element={<EventsPage />} />
                <Route path="studio" element={<MusicStudioPage />} />
                <Route path="messages" element={<MessagesPage />} />
                <Route path="notifications" element={<NotificationsPage />} />
                <Route path="profile" element={<ProfilePage />} />
                <Route path="profile/:uid" element={<ProfilePage />} />
                <Route path="settings" element={<SettingsPage />} />
                <Route path="admin" element={<AdminPage />} />
              </Route>
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          </Suspense>
        </BrowserRouter>
      </ToastProvider>
    </ErrorBoundary>
  );
}

export default App;
