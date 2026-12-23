import { useEffect, useState, type FormEvent } from 'react'
import { USER_ROLES, type User, type UserRole } from '../../types/user'
import { formatUserRole } from '../../utils/userDisplay'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { Modal } from '../ui/Modal'
import { SelectField } from '../ui/SelectField'
import './ChangeRoleModal.css'

type ChangeRoleModalProps = {
  isOpen: boolean
  user: User | null
  isSubmitting: boolean
  submitError?: string | null
  onClose: () => void
  onSubmit: (role: UserRole) => Promise<void>
}

export function ChangeRoleModal({
  isOpen,
  user,
  isSubmitting,
  submitError,
  onClose,
  onSubmit,
}: ChangeRoleModalProps) {
  const [role, setRole] = useState<UserRole>('QA')

  useEffect(() => {
    if (!isOpen || !user) {
      return
    }
    setRole(user.role)
  }, [isOpen, user])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    await onSubmit(role)
  }

  return (
    <Modal title="Change role" isOpen={isOpen} onClose={onClose} testId="change-role-modal">
      {submitError ? <Alert testId="change-role-error">{submitError}</Alert> : null}
      <p className="usr-details__hint">
        Change the role for {user?.fullName ?? 'this user'} ({user?.username}). This takes effect on the next
        request. You cannot change your own role.
      </p>
      <form className="usr-form" onSubmit={handleSubmit}>
        <SelectField
          id="change-user-role"
          label="Role"
          value={role}
          data-testid="user-role"
          options={USER_ROLES.map((value) => ({ value, label: formatUserRole(value) }))}
          onChange={(event) => setRole(event.target.value as UserRole)}
        />
        <div className="ui-modal-actions">
          <Button variant="ghost" type="button" disabled={isSubmitting} onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="submit"
            loading={isSubmitting}
            loadingLabel="Saving…"
            disabled={!user || role === user.role}
            data-testid="save-user-role"
          >
            Change role
          </Button>
        </div>
      </form>
    </Modal>
  )
}
