import { AlertTriangle, RotateCcw } from 'lucide-react'
import { Component, type ErrorInfo, type ReactNode } from 'react'

interface RouteErrorBoundaryProps {
  children: ReactNode
}

interface RouteErrorBoundaryState {
  hasError: boolean
  errorMessage: string
}

export class RouteErrorBoundary extends Component<
  RouteErrorBoundaryProps,
  RouteErrorBoundaryState
> {
  state: RouteErrorBoundaryState = {
    hasError: false,
    errorMessage: '',
  }

  static getDerivedStateFromError(error: Error): RouteErrorBoundaryState {
    return {
      hasError: true,
      errorMessage: error.message || 'Unexpected rendering error.',
    }
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error('[RouteErrorBoundary]', error, info.componentStack)
  }

  handleReset = (): void => {
    this.setState({ hasError: false, errorMessage: '' })
  }

  render(): ReactNode {
    if (this.state.hasError) {
      return (
        <div
          role="alert"
          className="rounded-xl border border-[#ef4444]/40 bg-[#13171e] p-6 text-xs text-slate-200"
        >
          <div className="flex items-start gap-3">
            <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-[#ef4444]" />
            <div className="space-y-2">
              <h2 className="text-sm font-semibold text-slate-100">
                Module Load / Render Error
              </h2>
              <p className="text-slate-400">
                This frontend view encountered an error ({this.state.errorMessage}). No exchange actions or backend calls were made.
              </p>
              <button
                type="button"
                onClick={this.handleReset}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 font-medium text-slate-200 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Retry Module
              </button>
            </div>
          </div>
        </div>
      )
    }

    return this.props.children
  }
}
