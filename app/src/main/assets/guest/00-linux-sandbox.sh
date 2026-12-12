export LANG=C.UTF-8
export TERM=${TERM:-xterm-256color}
export TMPDIR=/tmp
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
# Android 内核/seccomp 下 libuv 的 io_uring 不可用，关闭以免 node/npm 卡死
export UV_USE_IO_URING=0
export BROWSER=xdg-open
alias ls='ls --color=auto'
alias ll='ls -alF'
alias grep='grep --color=auto'
