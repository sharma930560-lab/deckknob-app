import { create } from 'zustand';
import {
  GoogleAuthProvider,
  createUserWithEmailAndPassword,
  onAuthStateChanged,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  updateProfile,
} from 'firebase/auth';
import type { DeckKnobUser } from '../models/types';
import { auth, isFirebaseConfigured } from '../services/firebase';
import { ENDPOINTS } from '../api/endpoints';
import { apiRequest, setStoredAccessToken } from '../services/djangoApi';
import { firestoreService } from '../services/firestoreService';

interface AuthState {
  user: DeckKnobUser | null;
  loading: boolean;
  error: string | null;
  initialized: boolean;
  init: () => () => void;
  login: (email: string, password: string) => Promise<void>;
  register: (email: string, password: string, username: string) => Promise<void>;
  loginWithGoogle: () => Promise<void>;
  sendPasswordReset: (email: string) => Promise<void>;
  logout: () => Promise<void>;
  updateLocalUser: (patch: Partial<DeckKnobUser>) => void;
  clearError: () => void;
}

function mapFirebaseUser(u: { uid: string; email: string | null; displayName: string | null; photoURL: string | null }): DeckKnobUser {
  const fallbackUsername = u.email?.split('@')[0] || 'selector';
  return {
    uid: u.uid,
    email: u.email,
    username: u.displayName || fallbackUsername,
    displayName: u.displayName || fallbackUsername,
    avatar: u.photoURL || '',
    bio: '',
    role: 'dj',
    genres: ['Techno', 'Afro House'],
    followersCount: 0,
    followingCount: 0,
    postsCount: 0,
    socialLinks: {},
  };
}

export const useAuthStore = create<AuthState>((set) => ({
  user: null,
  loading: false,
  error: null,
  initialized: false,

  init: () => {
    if (!auth || !isFirebaseConfigured) {
      set({ initialized: true, loading: false });
      return () => undefined;
    }
    let unsubProfile: (() => void) | null = null;
    const unsubAuth = onAuthStateChanged(auth, (fbUser) => {
      if (unsubProfile) {
        unsubProfile();
        unsubProfile = null;
      }
      if (!fbUser) {
        set({ user: null, initialized: true, loading: false });
        return;
      }
      set({ user: mapFirebaseUser(fbUser), initialized: true, loading: false });
      unsubProfile = firestoreService.subscribeUserProfile(fbUser.uid, (remote) => {
        if (!remote) return;
        set((state) => {
          if (!state.user || state.user.uid !== fbUser.uid) return state;
          const cleanPatch = Object.fromEntries(
            Object.entries(remote).filter(([, v]) => v !== undefined)
          ) as Partial<DeckKnobUser>;
          return { user: { ...state.user, ...cleanPatch } };
        });
      });
    });
    return () => {
      if (unsubProfile) unsubProfile();
      unsubAuth();
    };
  },

  login: async (email, password) => {
    set({ loading: true, error: null });
    try {
      if (auth && isFirebaseConfigured) {
        const cred = await signInWithEmailAndPassword(auth, email.trim(), password);
        set({ user: mapFirebaseUser(cred.user), loading: false });
        // Best-effort sync of Django JWT if backend is reachable
        try {
          const jwt = await apiRequest<{ access?: string }>(ENDPOINTS.login, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ username: email.trim(), password }),
          });
          if (jwt.access) setStoredAccessToken(jwt.access);
        } catch {
          // Firebase session stays valid even when local Django is offline
        }
        return;
      }
      throw new Error('Firebase credentials are not configured in .env. Add VITE_FIREBASE_* keys to sign in.');
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Login failed.';
      set({ error: msg, loading: false });
      throw e;
    }
  },

  register: async (email, password, username) => {
    set({ loading: true, error: null });
    try {
      if (!auth || !isFirebaseConfigured) {
        throw new Error('Firebase credentials are not configured in .env.');
      }
      const cred = await createUserWithEmailAndPassword(auth, email.trim(), password);
      await updateProfile(cred.user, { displayName: username.trim() });
      set({ user: mapFirebaseUser({ ...cred.user, displayName: username.trim() }), loading: false });
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Registration failed.';
      set({ error: msg, loading: false });
      throw e;
    }
  },

  loginWithGoogle: async () => {
    set({ loading: true, error: null });
    try {
      if (!auth || !isFirebaseConfigured) {
        throw new Error('Firebase credentials are not configured in .env.');
      }
      const provider = new GoogleAuthProvider();
      const cred = await signInWithPopup(auth, provider);
      set({ user: mapFirebaseUser(cred.user), loading: false });
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Google sign-in failed.';
      set({ error: msg, loading: false });
      throw e;
    }
  },

  sendPasswordReset: async (email) => {
    if (!auth || !isFirebaseConfigured) {
      throw new Error('Firebase credentials are not configured in .env.');
    }
    await sendPasswordResetEmail(auth, email.trim());
  },

  logout: async () => {
    setStoredAccessToken(null);
    if (auth && isFirebaseConfigured) {
      await signOut(auth);
    }
    set({ user: null, error: null });
  },

  updateLocalUser: (patch) =>
    set((state) => ({
      user: state.user ? { ...state.user, ...patch } : null,
    })),

  clearError: () => set({ error: null }),
}));
