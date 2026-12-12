window.__ModuleLoader__.load({
  id: '@local/dsh-pet-bridge',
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
      textDecoration: 'none',
      whiteSpace: 'nowrap',
      cursor: 'pointer',
    }

    function ConfigAction(props) {
      const subject = props && props.subject
      const pkg = subject && subject.pkg
      if (!pkg || pkg.name !== '@local/dsh-pet-bridge') return null
      return h(
        'a',
        {
          href: '/dsh-pet-bridge/admin',
          target: '_blank',
          rel: 'noopener noreferrer',
          style: buttonStyle,
          title: '打开桌宠 Web 控制台',
        },
        '桌宠配置',
      )
    }

    return {
      inject: ['slots'],
      apply(ctx) {
        ctx.slots.inject('plugins.detail.actions', () => ctx.slots.register({
          name: 'plugins.detail.actions',
          id: 'dsh-pet-admin',
          order: 10,
        }, ConfigAction))
      },
    }
  },
})
