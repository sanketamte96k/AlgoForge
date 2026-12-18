import {
  Activity,
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  Eye,
  EyeOff,
  Info,
  KeyRound,
  Loader2,
  Lock,
  Mail,
  ShieldCheck,
} from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { AuthVisualPanel } from '../components/auth/AuthVisualPanel'
import { useDemoAuth } from '../context/demoAuth'
import { ApiClientError } from '../services/apiClient'

type AuthStep = 'login' | 'forgot' | 'otp'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function LoginPage() {
  const navigate = useNavigate()
  const { completeDemoLogin, loginWithBackend } = useDemoAuth()

  const [step, setStep] = useState<AuthStep>('login')

  // Login form state (never persisted to browser storage)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [rememberMe, setRememberMe] = useState(false)
  const [loginError, setLoginError] = useState<string | null>(null)
  const [isSubmitting, setIsSubmitting] = useState(false)

  // Forgot password state
  const [resetEmail, setResetEmail] = useState('')
  const [resetError, setResetError] = useState<string | null>(null)
  const [resetSubmitted, setResetSubmitted] = useState(false)

  // Simulated 2FA OTP state
  const [otpCode, setOtpCode] = useState('')
  const [otpError, setOtpError] = useState<string | null>(null)
  const [isVerifyingOtp, setIsVerifyingOtp] = useState(false)

  const timerRef = useRef<number | null>(null)

  const clearPendingTimer = () => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current)
      timerRef.current = null
    }
  }

  useEffect(() => {
    return () => clearPendingTimer()
  }, [])

  const handleLoginSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const trimmedIdentifier = email.trim()
    if (!trimmedIdentifier) {
      setLoginError('Please enter your username or email address.')
      return
    }
    if (!password) {
      setLoginError('Please enter your password.')
      return
    }

    setLoginError(null)
    setIsSubmitting(true)
    clearPendingTimer()

    try {
      await loginWithBackend(trimmedIdentifier, password)
      setPassword('')
      setShowPassword(false)
      navigate('/', { replace: true })
    } catch (error) {
      if (error instanceof ApiClientError) {
        if (error.status === 0) {
          setLoginError(
            `${error.message} You can retry or enter Offline Demo Preview below.`,
          )
        } else {
          setLoginError(error.message)
        }
      } else {
        setLoginError('Authentication failed. Verify your credentials and try again.')
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  const handleEnterDemoPreview = () => {
    const trimmedEmail = email.trim()
    if (trimmedEmail && !EMAIL_PATTERN.test(trimmedEmail)) {
      setLoginError('Please enter a valid email address or clear it for demo preview.')
      return
    }
    setLoginError(null)
    setPassword('')
    setShowPassword(false)
    setOtpCode('')
    setOtpError(null)
    setStep('otp')
  }

  const handleForgotSubmit = (e: FormEvent) => {
    e.preventDefault()
    const trimmed = resetEmail.trim()
    if (!trimmed) {
      setResetError('Please enter your email address.')
      return
    }
    if (!EMAIL_PATTERN.test(trimmed)) {
      setResetError('Please enter a valid email address.')
      return
    }

    setResetError(null)
    setResetSubmitted(true)
  }

  const handleOtpSubmit = (e: FormEvent) => {
    e.preventDefault()
    const cleaned = otpCode.trim()
    if (!/^\d{6}$/.test(cleaned)) {
      setOtpError('Enter any 6-digit numeric verification code (e.g. 123456).')
      return
    }

    setOtpError(null)
    setIsVerifyingOtp(true)
    clearPendingTimer()

    timerRef.current = window.setTimeout(() => {
      setIsVerifyingOtp(false)
      completeDemoLogin()
      navigate('/', { replace: true })
    }, 350)
  }

  const handleReturnToLogin = () => {
    clearPendingTimer()
    setIsSubmitting(false)
    setIsVerifyingOtp(false)
    setLoginError(null)
    setResetError(null)
    setResetSubmitted(false)
    setOtpError(null)
    setOtpCode('')
    setStep('login')
  }

  return (
    <div className="min-h-dvh w-full overflow-x-hidden bg-[#0b0d10] text-slate-100">
      <div className="mx-auto grid min-h-dvh w-full max-w-[1440px] gap-5 px-4 py-5 sm:px-6 sm:py-8 lg:grid-cols-12 lg:items-center lg:gap-8 lg:px-10">
        {/* Left Column: Auth Card */}
        <main className="flex flex-col justify-center lg:col-span-5 xl:col-span-5">
          <div className="mx-auto w-full max-w-[440px] space-y-4">
            {/* Compact Top Brand Strip for Mobile/Desktop Consistency */}
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <div className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]">
                  <Activity className="h-4 w-4" aria-hidden="true" />
                </div>
                <span className="text-base font-semibold tracking-tight text-slate-100">
                  Algo<span className="text-[#9fe870]">Forge</span>
                </span>
              </div>
              <span className="rounded border border-[#252c38] bg-[#161b23] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                Terminal Auth
              </span>
            </div>

            {/* Auth Session Info Banner */}
            <div
              role="note"
              className="flex items-start gap-2.5 rounded-xl border border-[#9fe870]/30 bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-300"
            >
              <Info
                className="mt-0.5 h-4 w-4 shrink-0 text-[#9fe870]"
                aria-hidden="true"
              />
              <div>
                <p className="font-semibold text-[#9fe870]">
                  JWT Backend Sign-In & Offline Demo Preview
                </p>
                <p className="mt-0.5 text-[11px] leading-relaxed text-slate-400">
                  Sign in with your AlgoForge backend account for live REST & WebSocket notifications, or open the isolated Offline Demo Preview without a backend session.
                </p>
              </div>
            </div>

            {/* Auth Form Surface */}
            <section className="rounded-2xl border border-[#252c38] bg-[#13171e] p-5 shadow-2xl sm:p-6">
              {step === 'login' && (
                <div>
                  <header className="space-y-1">
                    <h1 className="text-xl font-semibold tracking-tight text-slate-100">
                      Welcome back
                    </h1>
                    <p className="text-xs text-slate-400">
                      Enter your AlgoForge username or email and password to authenticate.
                    </p>
                  </header>

                  <form
                    onSubmit={handleLoginSubmit}
                    noValidate
                    className="mt-5 space-y-4 text-xs"
                  >
                    {loginError && (
                      <div
                        role="alert"
                        className="flex items-start gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]"
                      >
                        <AlertCircle
                          className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#ef4444]"
                          aria-hidden="true"
                        />
                        <span>{loginError}</span>
                      </div>
                    )}

                    <div className="space-y-1.5">
                      <label
                        htmlFor="login-email"
                        className="block font-medium text-slate-300"
                      >
                        Username or email
                      </label>
                      <div className="relative">
                        <Mail
                          className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500"
                          aria-hidden="true"
                        />
                        <input
                          id="login-email"
                          type="text"
                          autoComplete="username"
                          value={email}
                          onChange={(e) => {
                            setEmail(e.target.value)
                            if (loginError) setLoginError(null)
                          }}
                          placeholder="trader@algoforge.io or username"
                          className="h-10 w-full rounded-lg border border-[#252c38] bg-[#0b0d10] pl-9 pr-3 text-sm text-slate-100 placeholder:text-slate-500 outline-none transition-colors focus:border-[#9fe870]"
                        />
                      </div>
                    </div>

                    <div className="space-y-1.5">
                      <label
                        htmlFor="login-password"
                        className="block font-medium text-slate-300"
                      >
                        Password
                      </label>
                      <div className="relative">
                        <Lock
                          className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500"
                          aria-hidden="true"
                        />
                        <input
                          id="login-password"
                          type={showPassword ? 'text' : 'password'}
                          autoComplete="off"
                          value={password}
                          onChange={(e) => {
                            setPassword(e.target.value)
                            if (loginError) setLoginError(null)
                          }}
                          placeholder="Enter your password"
                          className="h-10 w-full rounded-lg border border-[#252c38] bg-[#0b0d10] pl-9 pr-10 text-sm text-slate-100 placeholder:text-slate-500 outline-none transition-colors focus:border-[#9fe870]"
                        />
                        <button
                          type="button"
                          onClick={() => setShowPassword((prev) => !prev)}
                          aria-label={
                            showPassword ? 'Hide password' : 'Show password'
                          }
                          className="absolute right-1.5 top-1/2 inline-flex h-7 w-7 -translate-y-1/2 items-center justify-center rounded-md text-slate-400 transition-colors hover:bg-[#181d26] hover:text-slate-100"
                        >
                          {showPassword ? (
                            <EyeOff className="h-4 w-4" aria-hidden="true" />
                          ) : (
                            <Eye className="h-4 w-4" aria-hidden="true" />
                          )}
                        </button>
                      </div>
                    </div>

                    <div className="flex items-center justify-between gap-2">
                      <label className="inline-flex min-h-[36px] cursor-pointer items-center gap-2 text-slate-300 select-none">
                        <input
                          type="checkbox"
                          checked={rememberMe}
                          onChange={(e) => setRememberMe(e.target.checked)}
                          className="h-4 w-4 rounded border-[#323c4c] bg-[#0b0d10] accent-[#9fe870]"
                        />
                        <span>Remember me (UI preference)</span>
                      </label>

                      <button
                        type="button"
                        onClick={() => {
                          setResetEmail(email.trim())
                          setResetError(null)
                          setResetSubmitted(false)
                          setStep('forgot')
                        }}
                        className="min-h-[36px] px-1 font-medium text-[#9fe870] transition-colors hover:text-[#b5f28d] hover:underline"
                      >
                        Forgot password?
                      </button>
                    </div>

                    <button
                      type="submit"
                      disabled={isSubmitting}
                      className="inline-flex h-10 w-full items-center justify-center gap-2 rounded-lg bg-[#9fe870] px-4 text-sm font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-70"
                    >
                      {isSubmitting ? (
                        <>
                          <Loader2
                            className="h-4 w-4 animate-spin"
                            aria-hidden="true"
                          />
                          <span>Signing In...</span>
                        </>
                      ) : (
                        <span>Sign In</span>
                      )}
                    </button>

                    <button
                      type="button"
                      disabled={isSubmitting}
                      onClick={handleEnterDemoPreview}
                      className="inline-flex h-10 w-full items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#161b23] px-4 text-xs font-medium text-slate-200 transition-colors hover:border-[#323c4c] hover:text-white disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      <span>Enter Offline Demo Preview</span>
                    </button>
                  </form>
                </div>
              )}

              {step === 'forgot' && (
                <div>
                  <header className="space-y-1">
                    <div className="flex items-center gap-2">
                      <KeyRound
                        className="h-4 w-4 text-[#9fe870]"
                        aria-hidden="true"
                      />
                      <h1 className="text-lg font-semibold tracking-tight text-slate-100">
                        Password Recovery
                      </h1>
                    </div>
                    <p className="text-xs text-slate-400">
                      Frontend prototype recovery preview (no email or backend service connected).
                    </p>
                  </header>

                  <form
                    onSubmit={handleForgotSubmit}
                    noValidate
                    className="mt-5 space-y-4 text-xs"
                  >
                    {resetError && (
                      <div
                        role="alert"
                        className="flex items-start gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]"
                      >
                        <AlertCircle
                          className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#ef4444]"
                          aria-hidden="true"
                        />
                        <span>{resetError}</span>
                      </div>
                    )}

                    {resetSubmitted ? (
                      <div
                        role="status"
                        className="space-y-2 rounded-xl border border-amber-500/35 bg-amber-500/10 p-3.5 text-amber-200"
                      >
                        <div className="flex items-center gap-2 font-semibold">
                          <Info
                            className="h-4 w-4 shrink-0 text-amber-300"
                            aria-hidden="true"
                          />
                          <span>Password Recovery Not Connected</span>
                        </div>
                        <p className="text-[11px] leading-relaxed text-amber-100/90">
                          No reset link was emailed to{' '}
                          <span className="font-mono font-semibold">
                            {resetEmail.trim()}
                          </span>
                          . Password recovery and account email delivery are not connected in this frontend-only prototype.
                        </p>
                      </div>
                    ) : (
                      <div className="space-y-1.5">
                        <label
                          htmlFor="reset-email"
                          className="block font-medium text-slate-300"
                        >
                          Email address
                        </label>
                        <div className="relative">
                          <Mail
                            className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500"
                            aria-hidden="true"
                          />
                          <input
                            id="reset-email"
                            type="email"
                            autoComplete="email"
                            value={resetEmail}
                            onChange={(e) => {
                              setResetEmail(e.target.value)
                              if (resetError) setResetError(null)
                            }}
                            placeholder="operator@algoforge.demo"
                            className="h-10 w-full rounded-lg border border-[#252c38] bg-[#0b0d10] pl-9 pr-3 text-sm text-slate-100 placeholder:text-slate-500 outline-none transition-colors focus:border-[#9fe870]"
                          />
                        </div>
                      </div>
                    )}

                    {!resetSubmitted && (
                      <button
                        type="submit"
                        className="inline-flex h-10 w-full items-center justify-center rounded-lg bg-[#9fe870] px-4 text-sm font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d]"
                      >
                        Send Reset Link
                      </button>
                    )}

                    <button
                      type="button"
                      onClick={handleReturnToLogin}
                      className="inline-flex h-10 w-full items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#161b23] px-4 font-medium text-slate-200 transition-colors hover:border-[#323c4c] hover:text-white"
                    >
                      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
                      <span>Return to Login</span>
                    </button>
                  </form>
                </div>
              )}

              {step === 'otp' && (
                <div>
                  <header className="space-y-1">
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <ShieldCheck
                          className="h-4 w-4 text-[#9fe870]"
                          aria-hidden="true"
                        />
                        <h1 className="text-lg font-semibold tracking-tight text-slate-100">
                          Simulated 2FA Verification
                        </h1>
                      </div>
                      <span className="rounded border border-[#9fe870]/30 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
                        Simulated
                      </span>
                    </div>
                    <p className="text-xs text-slate-400">
                      Simulated step before entering the demo dashboard. Enter any 6-digit numeric code (e.g.{' '}
                      <code className="font-mono text-slate-200">123456</code>).
                    </p>
                  </header>

                  <form
                    onSubmit={handleOtpSubmit}
                    noValidate
                    className="mt-5 space-y-4 text-xs"
                  >
                    {otpError && (
                      <div
                        role="alert"
                        className="flex items-start gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]"
                      >
                        <AlertCircle
                          className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#ef4444]"
                          aria-hidden="true"
                        />
                        <span>{otpError}</span>
                      </div>
                    )}

                    <div className="space-y-1.5">
                      <label
                        htmlFor="otp-code"
                        className="block font-medium text-slate-300"
                      >
                        6-Digit Verification Code (Simulated)
                      </label>
                      <input
                        id="otp-code"
                        type="text"
                        inputMode="numeric"
                        autoComplete="one-time-code"
                        maxLength={6}
                        value={otpCode}
                        onChange={(e) => {
                          const digitsOnly = e.target.value.replace(/\D/g, '').slice(0, 6)
                          setOtpCode(digitsOnly)
                          if (otpError) setOtpError(null)
                        }}
                        placeholder="000000"
                        className="h-12 w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 text-center font-mono text-lg font-semibold tracking-[0.5em] text-slate-100 placeholder:text-slate-600 outline-none transition-colors focus:border-[#9fe870]"
                      />
                    </div>

                    <button
                      type="submit"
                      disabled={isVerifyingOtp}
                      className="inline-flex h-10 w-full items-center justify-center gap-2 rounded-lg bg-[#9fe870] px-4 text-sm font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-70"
                    >
                      {isVerifyingOtp ? (
                        <>
                          <Loader2
                            className="h-4 w-4 animate-spin"
                            aria-hidden="true"
                          />
                          <span>Verifying (Demo)...</span>
                        </>
                      ) : (
                        <>
                          <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                          <span>Verify & Continue</span>
                        </>
                      )}
                    </button>

                    <button
                      type="button"
                      onClick={handleReturnToLogin}
                      className="inline-flex h-10 w-full items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#161b23] px-4 font-medium text-slate-200 transition-colors hover:border-[#323c4c] hover:text-white"
                    >
                      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
                      <span>Back to Login</span>
                    </button>
                  </form>
                </div>
              )}
            </section>
          </div>
        </main>

        {/* Right Column: Institutional Crypto Terminal Brand Panel */}
        <div className="lg:col-span-7 lg:h-[620px] xl:col-span-7">
          <AuthVisualPanel />
        </div>
      </div>
    </div>
  )
}
