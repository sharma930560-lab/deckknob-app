import { Component, type ErrorInfo, type ReactNode } from 'react';

interface State {
  hasError: boolean;
  message: string;
}

export class ErrorBoundary extends Component<{ children: ReactNode }, State> {
  state: State = { hasError: false, message: '' };

  static getDerivedStateFromError(error: Error): State {
    return { hasError: true, message: error.message || 'Unexpected error occurred.' };
  }

  componentDidCatch(_error: Error, _info: ErrorInfo) {
    // Error captured cleanly by boundary fallback UI
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="flex min-h-[100dvh] items-center justify-center bg-[#0A0A0C] p-6 text-center">
          <div className="max-w-sm rounded-2xl border border-[#24242D] bg-[#141418] p-6">
            <h2 className="mb-2 text-lg font-bold text-[#DFE104]">Something went wrong</h2>
            <p className="mb-4 text-sm text-[#8E8E9F]">{this.state.message}</p>
            <button
              type="button"
              onClick={() => window.location.reload()}
              className="rounded-xl bg-[#DFE104] px-4 py-2.5 text-sm font-bold text-[#0A0A0C]"
            >
              Reload DECKKNOB
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}
