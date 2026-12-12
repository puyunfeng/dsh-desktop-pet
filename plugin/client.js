window.__ModuleLoader__.load({
  id: '@local/dsh-wakelamp-bridge',
  factory(require) {
    const React = require('react')
    const h = React.createElement

    const buttonStyle = {
      display: 'inline-flex',
      alignItems: 'center',
      height: '28px',
      padding: '0 12px',
      borderRadius: '999px',
      border: '1px solid var(--dsw-alias-border-secondary, rgba(127, 127, 127, 0.28))',
      background: 'var(--dsw-alias-bg-elevated, rgba(127, 127, 127, 0.12))',
      color: 'var(--dsw-alias-text-primary, inherit)',
      font: 'inherit',
      fontSize: '12px',
      fontWeight: 500,
      lineHeight: 1,
      whiteSpace: 'nowrap',
      cursor: 'pointer',
    }

    function openAdmin(event) {
      if (event && typeof event.preventDefault === 'function') event.preventDefault()
      const href = (window.location && window.location.href) || 'http://127.0.0.1/'
      const url = new URL('/dsh-wakelamp/admin', href).toString()
      // Navigate in the current renderer: dsh-app://app/... is forwarded to the
      // Host, while a browser HTTP origin keeps the same relative path.
      window.location.assign(url)
    }

    function ConfigAction(props) {
      const subject = props && props.subject
      const pkg = subject && subject.pkg
      if (!pkg || pkg.name !== '@local/dsh-wakelamp-bridge') return null
      return h(
        'button',
        {
          type: 'button',
          onClick: openAdmin,
          style: buttonStyle,
          title: '打开唤醒灯 Web 控制台',
        },
        '唤醒灯配置',
      )
    }

    return {
      inject: ['slots'],
      apply(ctx) {
        ctx.slots.inject('plugins.detail.actions', () => ctx.slots.register({
          name: 'plugins.detail.actions',
          id: 'dsh-wakelamp-admin',
          order: 10,
        }, ConfigAction))
      },
    }
  },
})
