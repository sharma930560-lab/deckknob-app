import { create } from 'zustand';

interface UIState {
  selectedGenre: string;
  unreadNotifications: number;
  setSelectedGenre: (genre: string) => void;
  setUnreadNotifications: (count: number) => void;
}

export const useUIStore = create<UIState>((set) => ({
  selectedGenre: 'All',
  unreadNotifications: 0,
  setSelectedGenre: (selectedGenre) => set({ selectedGenre }),
  setUnreadNotifications: (unreadNotifications) => set({ unreadNotifications }),
}));
