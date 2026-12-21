import { Eye, EyeOff } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { DeckKnobLogo } from '../components/DeckKnobLogo';
import { useToast } from '../contexts/ToastContext';
import { isFirebaseConfigured } from '../services/firebase';
import { useAuthStore } from '../stores/authStore';
import { validateEmail } from '../utilities/validation';

export function AuthPage() {
  const location = useLocation();
  const initialMode = location.pathname === '/register' ? 'register' : 'login';
  const [mode, setMode] = useState<'login' | 'register' | 'reset'>(initialMode);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [username, setUsername] = useState('');
  const [localError, setLocalError] = useState<string | null>(null);

  const { user, initialized, login, register, loginWithGoogle, sendPasswordReset, loading, error, clearError } =
    useAuthStore();
  const { showToast } = useToast();
  const navigate = useNavigate();
  const from = (location.state as { from?: string } | null)?.from || '/';

  useEffect(() => {
    if (initialized && user) {
      navigate(from, { replace: true });
    }
  }, [initialized, user, from, navigate]);

  const switchMode = (next: 'login' | 'register' | 'reset') => {
    setMode(next);
    setLocalError(null);
    clearError();
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setLocalError(null);
    clearError();
    if (!validateEmail(email)) {
      setLocalError('Please enter a valid email address.');
      return;
    }
    try {
      if (mode === 'reset') {
        await sendPasswordReset(email);
        showToast('Password reset email sent.', 'success');
        switchMode('login');
        return;
      }
      if (password.length < 6) {
        setLocalError('Password must be at least 6 characters.');
        return;
      }
      if (mode === 'login') {
        await login(email, password);
      } else {
        if (!username.trim()) {
          setLocalError('Please choose a username.');
          return;
        }
        await register(email, password, username);
      }
      navigate(from, { replace: true });
    } catch {
      // Honest Firebase/backend error shown inline via authStore.error
    }
  };

  const visibleError = localError || error;

  return (
    <div className="flex min-h-[100dvh] items-center justify-center bg-[#0A0A0C] px-4 py-8 pt-safe pb-safe">
      <div className="relative w-full max-w-md overflow-hidden rounded-3xl border border-[#24242D] bg-[#141418] p-6 sm:p-8 shadow-[0_0_60px_rgba(223,225,4,0.06)]">
        <div className="pointer-events-none absolute inset-x-0 top-0 h-1 bg-gradient-to-r from-transparent via-[#DFE104] to-transparent" />

        <div className="mb-6 flex flex-col items-center text-center">
          <DeckKnobLogo size={40} />
          <h1 className="mt-4 text-xl font-extrabold tracking-tight text-[#F0F0F5]">
            {mode === 'login'
              ? 'Welcome back'
              : mode === 'register'
              ? 'Create your account'
              : 'Reset password'}
          </h1>
          <p className="mt-1.5 text-sm text-[#8E8E9F]">
            {mode === 'login'
              ? 'Sign in with your DECKKNOB account — synced with Android.'
              : mode === 'register'
              ? 'Join DJs, selectors, and nightlife fans on DECKKNOB.'
              : 'Enter your email to receive a password reset link.'}
          </p>
        </div>

        {!isFirebaseConfigured && (
          <div className="mb-4 rounded-xl border border-[#DFE104]/30 bg-[#DFE104]/10 p-3 text-xs text-[#DFE104]">
            Configure <code>VITE_FIREBASE_API_KEY</code> and <code>VITE_FIREBASE_APP_ID</code> in{' '}
            <code>deckknob-website/.env</code> to enable live sign-in with project <code>deckknob-684f7</code>.
          </div>
        )}

        {visibleError && (
          <div
            role="alert"
            className="mb-4 rounded-xl border border-[#FF453A]/40 bg-[#FF453A]/10 p-3 text-xs text-[#FF8A80]"
          >
            {visibleError}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-3.5" noValidate>
          {mode === 'register' && (
            <div>
              <label htmlFor="auth-username" className="mb-1 block text-xs font-semibold text-[#8E8E9F]">
                Username
              </label>
              <input
                id="auth-username"
                type="text"
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="dj_selector"
                className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-3 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
              />
            </div>
          )}

          <div>
            <label htmlFor="auth-email" className="mb-1 block text-xs font-semibold text-[#8E8E9F]">
              Email
            </label>
            <input
              id="auth-email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
              className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3.5 py-3 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
            />
          </div>

          {mode !== 'reset' && (
            <div>
              <label htmlFor="auth-password" className="mb-1 block text-xs font-semibold text-[#8E8E9F]">
                Password
              </label>
              <div className="relative">
                <input
                  id="auth-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  className="w-full rounded-xl border border-[#24242D] bg-[#0A0A0C] py-3 pl-3.5 pr-11 text-[#F0F0F5] placeholder-[#5A5A6A] focus:border-[#DFE104] focus:outline-none"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((v) => !v)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  className="touch-target absolute right-1 top-1/2 flex -translate-y-1/2 items-center justify-center rounded-lg text-[#8E8E9F] hover:text-[#F0F0F5]"
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>
          )}

          <button
            type="submit"
            disabled={loading}
            className="touch-target w-full rounded-xl bg-[#DFE104] py-3 text-sm font-extrabold text-[#0A0A0C] transition hover:brightness-105 disabled:opacity-50"
          >
            {loading
              ? 'Please wait...'
              : mode === 'login'
              ? 'Sign In'
              : mode === 'register'
              ? 'Create Account'
              : 'Send Reset Link'}
          </button>
        </form>

        {mode !== 'reset' && (
          <button
            type="button"
            disabled={loading}
            onClick={() => loginWithGoogle().then(() => navigate(from, { replace: true })).catch(() => undefined)}
            className="touch-target mt-3 w-full rounded-xl border border-[#24242D] bg-[#1E1E26] py-3 text-sm font-semibold text-[#F0F0F5] transition hover:border-[#DFE104]/50 disabled:opacity-50"
          >
            Continue with Google
          </button>
        )}

        <div className="mt-5 flex flex-wrap items-center justify-between gap-2 text-xs text-[#8E8E9F]">
          {mode === 'login' ? (
            <>
              <button type="button" onClick={() => switchMode('reset')} className="hover:text-[#DFE104]">
                Forgot password?
              </button>
              <button type="button" onClick={() => switchMode('register')} className="font-semibold text-[#DFE104]">
                Create account
              </button>
            </>
          ) : (
            <button type="button" onClick={() => switchMode('login')} className="font-semibold text-[#DFE104]">
              Back to Sign In
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
export default AuthPage;
