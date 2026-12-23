import './Alert.css'

type AlertProps = {
  children: string
  testId?: string
  tone?: 'error' | 'success'
}

export function Alert({ children, testId, tone = 'error' }: AlertProps) {
  return (
    <p
      className={tone === 'success' ? 'ui-alert ui-alert--success' : 'ui-alert'}
      role={tone === 'success' ? 'status' : 'alert'}
      data-testid={testId}
    >
      {children}
    </p>
  )
}
