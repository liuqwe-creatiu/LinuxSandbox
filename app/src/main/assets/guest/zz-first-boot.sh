# LinuxSandbox：首次打开终端时自动配置环境（Node.js/npm、@aliyun-meoo/cli、meoo login）
if [ "$(id -u)" = "0" ] && [ -t 0 ] && [ ! -f /var/lib/linux-sandbox/setup-done ] \
   && [ -z "$LINUX_SANDBOX_SETUP_RUNNING" ] && [ -x /usr/local/bin/linux-sandbox-setup ]; then
  LINUX_SANDBOX_SETUP_RUNNING=1 /usr/local/bin/linux-sandbox-setup
  hash -r
fi
cd "$HOME" 2>/dev/null
