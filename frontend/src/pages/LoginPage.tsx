import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { getSafeRedirectPath } from '../auth/redirect'
import { useAuth } from '../auth/AuthContext'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { PasswordField } from '../components/ui/PasswordField'
import { TextField } from '../components/ui/TextField'
import { usePageTitle } from '../hooks/usePageTitle'
import { readAuthApiError } from '../services/authService'
import { APP_NAME, ROUTE_PATHS } from '../utils/routes'
import './LoginPage.css'

type FieldErrors = {
  identifier?: string
  password?: string
}

export function LoginPage() {
  usePageTitle('Login')
  const { login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [identifier, setIdentifier] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const registered = Boolean((location.state as { registered?: boolean } | null)?.registered)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextFieldErrors = validateLoginFields(identifier, password)
    setFieldErrors(nextFieldErrors)
    setFormError(null)

    if (nextFieldErrors.identifier || nextFieldErrors.password) {
      return
    }

    setIsSubmitting(true)
    try {
      await login(identifier, password)
      navigate(getSafeRedirectPath(location.state), { replace: true })
    } catch (error) {
      setFormError(readAuthApiError(error))
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <div className="login-page" data-testid="login-page">
      <div className="login-page__card">
        <div className="login-page__brand-row">
          <span className="login-page__logo" aria-hidden="true">
            DF
          </span>
          <p className="login-page__brand">{APP_NAME}</p>
        </div>
        <h1 className="login-page__title">Sign in</h1>
        <p className="login-page__hint">
          Bug tracking and test management for QA, developers, and project managers.
        </p>
        {registered ? <Alert>Account created. Sign in with your username or email.</Alert> : null}
        {formError ? <Alert testId="login-error">{formError}</Alert> : null}
        <form className="login-page__form" onSubmit={handleSubmit} noValidate>
          <TextField
            id="identifier"
            name="identifier"
            label="Username or email"
            autoComplete="username"
            value={identifier}
            error={fieldErrors.identifier}
            disabled={isSubmitting}
            data-testid="login-username"
            onChange={(event) => setIdentifier(event.target.value)}
          />
          <PasswordField
            id="password"
            name="password"
            label="Password"
            autoComplete="current-password"
            value={password}
            error={fieldErrors.password}
            disabled={isSubmitting}
            data-testid="login-password"
            onChange={(event) => setPassword(event.target.value)}
          />
          <Button
            className="login-page__submit"
            type="submit"
            loading={isSubmitting}
            loadingLabel="Signing in…"
            data-testid="login-submit"
          >
            Sign in
          </Button>
        </form>
        <p className="login-page__hint">
          No account yet? <Link to={ROUTE_PATHS.register} data-testid="login-register-link">Create one</Link>
        </p>
      </div>
    </div>
  )
}

function validateLoginFields(identifier: string, password: string): FieldErrors {
  const errors: FieldErrors = {}
  if (!identifier.trim()) {
    errors.identifier = 'Enter your username or email.'
  }
  if (!password) {
    errors.password = 'Enter your password.'
  }
  return errors
}
