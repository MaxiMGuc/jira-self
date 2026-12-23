import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { PasswordField } from '../components/ui/PasswordField'
import { SelectField } from '../components/ui/SelectField'
import { TextField } from '../components/ui/TextField'
import { usePageTitle } from '../hooks/usePageTitle'
import { readAuthApiError, register } from '../services/authService'
import { ROUTE_PATHS, APP_NAME } from '../utils/routes'
import { isValidUserEmail } from '../utils/userDisplay'
import './LoginPage.css'

type FieldErrors = {
  fullName?: string
  username?: string
  email?: string
  password?: string
  confirmPassword?: string
  role?: string
}

const PUBLIC_ROLES = [
  { value: 'QA', label: 'QA' },
  { value: 'DEVELOPER', label: 'Developer' },
  { value: 'PROJECT_MANAGER', label: 'Project manager' },
] as const

export function RegisterPage() {
  usePageTitle('Register')
  const navigate = useNavigate()
  const [fullName, setFullName] = useState('')
  const [username, setUsername] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [role, setRole] = useState('QA')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextErrors = validateRegister(fullName, username, email, password, confirmPassword, role)
    setFieldErrors(nextErrors)
    setFormError(null)
    if (Object.keys(nextErrors).length > 0) {
      return
    }
    setIsSubmitting(true)
    try {
      await register({
        fullName: fullName.trim(),
        username: username.trim(),
        email: email.trim(),
        password,
        confirmPassword,
        role: role as 'QA' | 'DEVELOPER' | 'PROJECT_MANAGER',
      })
      navigate(ROUTE_PATHS.login, { replace: true, state: { registered: true } })
    } catch (error) {
      setFormError(readAuthApiError(error))
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <div className="login-page" data-testid="register-page">
      <div className="login-page__card">
        <div className="login-page__brand-row">
          <span className="login-page__logo" aria-hidden="true">
            DF
          </span>
          <p className="login-page__brand">{APP_NAME}</p>
        </div>
        <h1 className="login-page__title">Create account</h1>
        <p className="login-page__hint">Register as QA, developer, or project manager. Administrators are created separately.</p>
        {formError ? <Alert testId="register-error">{formError}</Alert> : null}
        <form className="login-page__form" onSubmit={handleSubmit} noValidate>
          <TextField
            id="fullName"
            label="Full name"
            value={fullName}
            error={fieldErrors.fullName}
            disabled={isSubmitting}
            data-testid="register-full-name"
            onChange={(event) => setFullName(event.target.value)}
          />
          <TextField
            id="username"
            label="Username"
            value={username}
            error={fieldErrors.username}
            disabled={isSubmitting}
            data-testid="register-username"
            onChange={(event) => setUsername(event.target.value)}
          />
          <TextField
            id="email"
            label="Email"
            type="email"
            value={email}
            error={fieldErrors.email}
            disabled={isSubmitting}
            data-testid="register-email"
            onChange={(event) => setEmail(event.target.value)}
          />
          <PasswordField
            id="password"
            label="Password"
            value={password}
            error={fieldErrors.password}
            disabled={isSubmitting}
            data-testid="register-password"
            onChange={(event) => setPassword(event.target.value)}
          />
          <PasswordField
            id="confirmPassword"
            label="Confirm password"
            value={confirmPassword}
            error={fieldErrors.confirmPassword}
            disabled={isSubmitting}
            data-testid="register-confirm-password"
            onChange={(event) => setConfirmPassword(event.target.value)}
          />
          <SelectField
            id="role"
            label="Role"
            value={role}
            error={fieldErrors.role}
            disabled={isSubmitting}
            data-testid="register-role"
            options={PUBLIC_ROLES.map((item) => ({ value: item.value, label: item.label }))}
            onChange={(event) => setRole(event.target.value)}
          />
          <Button className="login-page__submit" type="submit" loading={isSubmitting} data-testid="register-submit">
            Create account
          </Button>
        </form>
        <p className="login-page__hint">
          Already registered? <Link to={ROUTE_PATHS.login}>Sign in</Link>
        </p>
      </div>
    </div>
  )
}

function validateRegister(
  fullName: string,
  username: string,
  email: string,
  password: string,
  confirmPassword: string,
  role: string,
): FieldErrors {
  const errors: FieldErrors = {}
  if (!fullName.trim()) {
    errors.fullName = 'Enter your full name.'
  }
  if (!username.trim()) {
    errors.username = 'Enter a username.'
  }
  if (!email.trim()) {
    errors.email = 'Enter an email address.'
  } else if (!isValidUserEmail(email.trim())) {
    errors.email = 'Enter a valid email address.'
  }
  if (!password) {
    errors.password = 'Enter a password.'
  } else if (password.length < 8) {
    errors.password = 'Password must be at least 8 characters.'
  }
  if (password !== confirmPassword) {
    errors.confirmPassword = 'Passwords do not match.'
  }
  if (role !== 'QA' && role !== 'DEVELOPER' && role !== 'PROJECT_MANAGER') {
    errors.role = 'Choose QA, Developer, or Project manager.'
  }
  return errors
}
