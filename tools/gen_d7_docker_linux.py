"""D7.5/D7.6: Docker / Linux advanced chapters. Source: runoob Docker & Linux."""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D7 工程化与工具链'

DOCKER = [
    ('Docker 镜像与容器', 'Distinguish images from containers', 3, [
        c1('Docker 镜像和容器的关系是？', ['同一概念', '镜像是模板，容器是镜像的运行实例', '容器是模板', '互相独立'], [1],
           '镜像（只读模板）类似于类，容器（运行实例）类似于对象。'),
        c3('Docker 容器共享宿主机内核，因此比虚拟机更轻量。', True,
           '容器不需要独立的 OS，启动速度秒级。'),
    ]),
    ('Dockerfile', 'Write efficient Dockerfiles', 3, [
        c1('Dockerfile 中 RUN 和 CMD 的区别是？', ['没有区别', 'RUN 在构建时执行，CMD 在容器启动时执行', 'RUN 更快', 'CMD 只支持脚本'], [1],
           'RUN 在镜像构建时执行（产生层）；CMD 是容器默认启动命令。'),
        c3('Dockerfile 的每一行指令都会创建一个新的镜像层。', True,
           '这是分层缓存的基础，优化构建速度的关键。'),
    ]),
    ('Docker Compose', 'Define multi-container applications', 3, [
        c1('docker-compose.yml 的核心作用是？', ['构建单个镜像', '定义多容器应用及其网络/卷/依赖', '监控容器', '安全扫描'], [1],
           '一个 YAML 文件定义完整应用栈（多个服务、网络、数据卷）。'),
        c3('depends_on 可以控制服务启动顺序，但不等待服务就绪。', True,
           '需配合 healthcheck 实现真正的就绪等待。'),
    ]),
    ('Docker 网络', 'Understand container networking', 3, [
        c1('Docker 默认的网络模式是？', ['host', 'bridge', 'none', 'overlay'], [1],
           'bridge 是默认模式，容器有独立 IP，通过 NAT 访问外网。host 模式共享宿主网络。'),
        c3('同一自定义 bridge 网络中的容器可以通过服务名互相访问。', True,
           'Docker 内置 DNS 解析服务名。'),
    ]),
    ('Docker 数据卷', 'Persist data with volumes', 3, [
        c1('Docker 数据卷（volume）相比 bind mount 的优势是？', ['更灵活', '由 Docker 管理，不受宿主目录结构影响', '更快', '更安全'], [1],
           'volume 由 Docker 管理（存于 /var/lib/docker/volumes），bind mount 直接映射宿主路径。'),
        c3('容器删除时数据卷不会自动删除。', True,
           'volume 是持久化存储，除非显式 docker volume rm。'),
    ]),
    ('Docker 镜像仓库', 'Push and pull images', 3, [
        c1('Docker Hub 的私有仓库有什么限制？', ['无限制', '免费账户只能有一个私有仓库', '必须付费', '不支持推送'], [1],
           '免费账户限 1 个私有仓库；GitHub Container Registry 等替代更灵活。'),
        c3('docker tag 可以为镜像添加额外的标签名。', True,
           '一个镜像可以有多个 tag 指向同一镜像 ID。'),
    ]),
]

LINUX = [
    ('Linux 进程管理', 'Monitor and control processes', 3, [
        c1('top 命令中 PR 和 NI 列分别表示？', ['内存和 CPU', '优先级和 nice 值', '线程数和句柄数', '启动时间和运行时间'], [1],
           'PR 是实际优先级，NI 是 nice 值（-20 到 19，越小优先级越高）。'),
        c3('kill -9 发送 SIGKILL 信号，进程无法捕获或忽略。', True,
           'SIGKILL 由内核强制终止；kill -15 (SIGTERM) 允许进程优雅退出。'),
    ]),
    ('Shell 脚本', 'Write robust shell scripts', 3, [
        c1('set -e 在 shell 脚本中的作用是？', ['调试模式', '遇到命令返回非零时立即退出', '忽略错误', '并行执行'], [1],
           'set -e（errexit）让脚本在任一命令失败时立即终止，防止错误级联。'),
        c3('"$@" 引用所有位置参数，保持原始分词。', True,
           '与 $* 的区别是 $@ 保留参数中的空格作为分隔。'),
    ]),
    ('Linux 权限系统', 'Understand file permissions and ownership', 3, [
        c1('chmod 755 file 的权限是？', ['所有者读写、组读写、其他读', '所有者读写执行、组和其他读执行', '全部只读', '无权限'], [1],
           '7=rwx、5=r-x。数字模式：7=4+2+1、5=4+0+1。'),
        c3('SUID 位使程序以文件所有者身份运行。', True,
           '如 passwd 命令以 root 运行来修改密码文件。'),
    ]),
    ('Linux 系统监控', 'Monitor system performance', 3, [
        c1('查看磁盘使用率的命令是？', ['free', 'df -h', 'top', 'netstat'], [1],
           'df -h 查看磁盘分区使用率；du 查看目录占用。free 查看内存。'),
        c3('iostat 可以查看磁盘 IO 性能指标。', True,
           '关注 %util、await、r/s、w/s 等列。'),
    ]),
    ('Linux 网络配置', 'Configure and troubleshoot networking', 3, [
        c1('ss -tlnp 中 -t 表示什么？', ['TCP 连接', '监听状态', '进程信息', 'UDP 连接'], [0],
           'ss 是 netstat 的现代替代。-t TCP、-u UDP、-l 监听、-n 数字格式、-p 进程。'),
        c3('ping 不通目标不代表端口不通，可能只是 ICMP 被防火墙拦截。', True,
           '应用层连通性用 telnet/nc 测试更可靠。'),
    ]),
    ('Linux 服务管理', 'Manage services with systemd', 3, [
        c1('systemctl start 和 enable 的区别是？', ['没有区别', 'start 立即启动，enable 设为开机自启', 'start 更安全', 'enable 不需要 root'], [1],
           'start/stop 控制当前运行状态；enable/disable 控制开机自动启动。'),
        c3('journalctl -u service 可以查看指定服务的日志。', True,
           'journalctl 是 systemd 的日志管理工具。'),
    ]),
]

PKG = build_package('D7-docker-linux-v2', DOMAIN, [(5, DOCKER), (6, LINUX)])
write(PKG, 'd7-docker-linux-v2.json')
