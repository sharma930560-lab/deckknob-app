import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { CreateGroupModal } from '../src/components/CreateGroupModal';
import { CreatePostModal } from '../src/components/CreatePostModal';
import { FlameLikeButton } from '../src/components/FlameLikeButton';
import { GifPickerModal } from '../src/components/GifPickerModal';
import { StoryEditorModal } from '../src/components/StoryEditorModal';
import { ToastProvider } from '../src/contexts/ToastContext';
import { MusicStudioPage } from '../src/pages/MusicStudioPage';
import { ProfilePage } from '../src/pages/ProfilePage';

describe('FlameLikeButton', () => {
  it('renders count, aria-pressed state, and calls onToggle', () => {
    const onToggle = vi.fn();
    render(<FlameLikeButton liked={true} count={42} onToggle={onToggle} ariaLabel="Flame like" />);
    const btn = screen.getByRole('button', { name: 'Flame like' });
    expect(btn).toHaveAttribute('aria-pressed', 'true');
    expect(btn).toHaveTextContent('42');
    fireEvent.click(btn);
    expect(onToggle).toHaveBeenCalledTimes(1);
  });
});

describe('MusicStudioPage', () => {
  it('displays honest error and retry button when backend returns 503', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ detail: 'Demucs worker unavailable on core web service.' }), {
          status: 503,
          headers: { 'content-type': 'application/json' },
        })
      )
    );

    render(
      <ToastProvider>
        <MusicStudioPage />
      </ToastProvider>
    );

    expect(await screen.findByText(/Demucs worker unavailable/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
    vi.unstubAllGlobals();
  });
});

describe('Phase 2 Interactive Modals', () => {
  it('renders StoryEditorModal with privacy selector and publish button', () => {
    render(
      <ToastProvider>
        <StoryEditorModal open={true} onClose={vi.fn()} />
      </ToastProvider>
    );
    expect(screen.getByText('Create Story')).toBeInTheDocument();
    expect(screen.getByLabelText('Audience')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Publish Story/i })).toBeDisabled();
  });

  it('renders CreatePostModal with genre selector and composer', () => {
    render(
      <ToastProvider>
        <CreatePostModal open={true} onClose={vi.fn()} />
      </ToastProvider>
    );
    expect(screen.getByText('Create Post')).toBeInTheDocument();
    expect(screen.getByLabelText('Post genre')).toBeInTheDocument();
  });

  it('renders CreateGroupModal with disappearing toggle', () => {
    render(
      <ToastProvider>
        <CreateGroupModal open={true} onClose={vi.fn()} onCreated={vi.fn()} />
      </ToastProvider>
    );
    expect(screen.getByText('New Group Chat')).toBeInTheDocument();
    expect(screen.getByText(/disappearing messages/i)).toBeInTheDocument();
  });

  it('renders GifPickerModal honest unconfigured state', () => {
    render(<GifPickerModal open={true} onClose={vi.fn()} />);
    expect(screen.getByText(/VITE_GIPHY_API_KEY/i)).toBeInTheDocument();
  });
});

describe('ProfilePage Android Parity', () => {
  it('renders header, 4 stats, 5 Android tabs, and Edit Profile modal', () => {
    render(
      <MemoryRouter>
        <ToastProvider>
          <ProfilePage />
        </ToastProvider>
      </MemoryRouter>
    );
    expect(screen.getByText('DECKKNOB PROFILE')).toBeInTheDocument();
    expect(screen.getByText('POSTS')).toBeInTheDocument();
    expect(screen.getByText('KLYPS')).toBeInTheDocument();
    expect(screen.getByText('FOLLOWERS')).toBeInTheDocument();
    expect(screen.getByText('FOLLOWING')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Posts' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Klyps' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Saved' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Demos' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Calendar' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /EDIT PROFILE/i }));
    expect(screen.getByLabelText('Primary genre')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('SoundCloud URL')).toBeInTheDocument();
  });
});
