#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""P19-C 第三批（D3 部分）：操作系统进阶 24 KP。新开 D3.14 章。

用法：python tools/gen_expand_d3c.py
输出：app/src/main/assets/content/d3-os-advanced-v1.json
"""
import json
import os

ROWS = [
    ("虚拟内存的目的", "能说明虚拟内存让进程拥有独立连续地址空间", [],
     "https://en.wikipedia.org/wiki/Virtual_memory",
     "虚拟内存机制最核心的作用是？",
     "让每个进程看到独立、连续且受保护的地址空间，并可用磁盘扩展物理内存",
     ["让 CPU 运行更快", "把程序编译成机器码", "自动压缩文件"],
     "MMU 通过页表把虚拟地址翻译成物理地址：进程之间互不可见，物理内存不足时把冷页换出到磁盘。这既提供隔离，又扩展了可用内存。"),
    ("缺页中断的处理", "能说明缺页时由内核加载页面再重试指令", [1],
     "https://en.wikipedia.org/wiki/Page_fault",
     "访问的页面不在物理内存时，CPU 会触发缺页中断，随后？",
     "内核从磁盘调入该页、更新页表，然后重新执行引发缺页的指令",
     ["直接终止进程", "返回 0 值给程序", "跳过该条指令继续执行"],
     "缺页是正常机制而非错误。内核处理完把页表项标记为有效，返回用户态重新执行同一条指令，这次翻译就成功了。"),
    ("页面置换算法 LRU", "能说明 LRU 基于最近使用近似未来", [2],
     "https://en.wikipedia.org/wiki/Page_replacement_algorithm",
     "LRU 页面置换算法的假设是？",
     "最近最久未使用的页面，将来最不可能被用到",
     ["最先加载的页面最该淘汰", "随机淘汰即可", "访问次数最多的页面该淘汰"],
     "利用时间局部性：近期频繁访问的页大概率还会被用。精确 LRU 开销大，实际系统常用 Clock（二次机会）等近似实现。"),
    ("Belady 异常", "能说明 FIFO 增加页框反而缺页更多", [3],
     "https://en.wikipedia.org/wiki/Belady%27s_anomaly",
     "哪种页面置换算法可能出现「物理页框增多、缺页率反而上升」的异常？",
     "FIFO",
     ["LRU", "OPT", "Clock"],
     "FIFO 只看进入时间，会淘汰掉仍被频繁使用的老页。LRU 与 OPT 属于「栈式算法」，页框增加时缺页率单调不增，因此不会有 Belady 异常。"),
    ("抖动（thrashing）的成因", "能说明内存不足导致频繁换页", [2],
     "https://en.wikipedia.org/wiki/Thrashing_(computer_science)",
     "系统出现「抖动」时的典型表现与成因是？",
     "CPU 利用率低但磁盘 IO 极高，因为进程的活跃页装不下、反复换入换出",
     ["CPU 过热降频", "磁盘坏道", "网络带宽耗尽"],
     "并发进程过多导致工作集总和大过物理内存时，每次调度都要大量换页，CPU 大部分时间在等 IO。缓解要靠降低并发度或增加内存。"),
    ("内存映射文件", "能说明 mmap 把文件映射到地址空间", [1],
     "https://en.wikipedia.org/wiki/Memory-mapped_file",
     "用 mmap 把文件映射到进程地址空间后，读写文件内容的方式是？",
     "像访问内存一样读写，由操作系统按页同步到磁盘",
     ["必须先调用 read/write 拷贝到缓冲区", "只能读不能写",
      "文件会被整体加载到内存中"],
     "mmap 省掉了用户态与内核态之间的数据拷贝，适合大文件随机访问与多进程共享；代价是需要关注同步时机（msync）与缺页开销。"),
    ("文件描述符的本质", "能说明它是进程级的小整数索引", [],
     "https://en.wikipedia.org/wiki/File_descriptor",
     "Linux 中文件描述符（fd）本质上是？",
     "进程私有的、指向内核文件表项的小整数索引",
     ["磁盘上的文件路径", "文件的完整内容", "线程 ID"],
     "open 返回的整数是该进程 fd 表的下标，表项指向内核的打开文件描述。因此同一文件在不同进程里的 fd 数值可能不同，且可被 fork 继承。"),
    ("硬链接与软链接的区别", "能说明硬链接共享 inode、软链接是路径引用", [7],
     "https://en.wikipedia.org/wiki/Hard_link",
     "Linux 中硬链接与符号链接（软链接）的本质区别是？",
     "硬链接指向同一 inode，软链接是存放目标路径的独立文件",
     ["硬链接能跨文件系统，软链接不能", "硬链接可以指向目录，软链接不能",
      "两者完全等价"],
     "硬链接只是给同一 inode 增加一个目录项，删除任一链接文件仍在；软链接是内容为目标路径的小文件，目标不存在时会失效（悬空链接）。硬链接不能跨文件系统。"),
    ("僵尸进程的成因", "能说明子进程退出后父进程未回收", [],
     "https://en.wikipedia.org/wiki/Zombie_process",
     "Linux 中出现僵尸进程（zombie）的原因是？",
     "子进程已退出，但父进程尚未调用 wait 读取其退出状态",
     ["子进程占用了过多内存", "父进程被杀死", "进程处于死循环"],
     "退出状态需保留给父进程读取，因此内核保留一条极小的进程表项。父进程 wait 后消失；父进程也退出时由 init 收养并回收。"),
    ("孤儿进程与 init 收养", "能说明父进程先退出时子进程被收养", [9],
     "https://en.wikipedia.org/wiki/Orphan_process",
     "父进程先于子进程退出，子进程会？",
     "被 init（或 systemd）收养，继续正常运行",
     ["立即被杀死", "变成僵尸进程", "暂停执行直到父进程恢复"],
     "孤儿进程不是问题：被 init 接管后正常回收。反过来「子先退、父不 wait」才产生僵尸，二者方向相反。"),
    ("信号与中断的区别", "能说明信号是进程间异步通知", [7],
     "https://en.wikipedia.org/wiki/Signal_(IPC)",
     "Linux 中 SIGKILL 与 SIGTERM 的关键区别是？",
     "SIGKILL 不可被捕获或忽略，SIGTERM 可由进程自行处理",
     ["SIGKILL 需要 root 才能发送", "SIGTERM 无法终止进程",
      "两者完全相同"],
     "SIGTERM 是「请优雅退出」，进程可捕获并做清理；SIGKILL 由内核直接终止，进程没有任何机会收尾。因此应先 TERM 再 KILL。"),
    ("管道的半双工特性", "能说明匿名管道是单向字节流", [7],
     "https://en.wikipedia.org/wiki/Pipeline_(Unix)",
     "Linux 匿名管道的典型特性是？",
     "单向的字节流，通常配合 fork 用于父子进程通信",
     ["双向且保留消息边界", "只能传输结构体", "容量固定为 1 字节"],
     "匿名管道半双工、无消息边界（读到的可能不是一次写入的全部内容）。命名管道（FIFO）可跨无关进程，但仍是无边界字节流。"),
    ("共享内存为何最快", "能说明共享内存省去数据拷贝", [12],
     "https://en.wikipedia.org/wiki/Shared_memory",
     "进程间通信方式中，共享内存通常最快，原因是？",
     "两端直接读写同一块物理内存，不经过内核的拷贝与切换",
     ["它使用了更快的网络协议", "它自动压缩了数据",
      "它不需要任何同步"],
     "管道/消息队列都要经过内核中转拷贝，共享内存直接映射同一物理页，省掉两次拷贝。代价是必须由使用者自己加锁保证同步。"),
    ("线程同步与进程同步的开销", "能说明进程间同步更重", [13],
     "https://en.wikipedia.org/wiki/Process_synchronization",
     "相比线程同步，进程间同步通常更重的原因是？",
     "进程地址空间隔离，无法直接用普通内存锁，需要共享内存或内核对象",
     ["进程数总是更少", "进程不能并发", "进程没有调度权"],
     "同一进程内线程共享内存，用原子量/互斥量即可；跨进程要先建立共享映射或用信号量等内核对象，涉及系统调用，开销更大。"),
    ("fork 的写时复制", "能说明 fork 后共享物理页直到写入", [],
     "https://en.wikipedia.org/wiki/Copy-on-write",
     "Linux 的 fork 采用写时复制（COW），其效果是？",
     "父子进程先共享物理页，任一方写入时才真正复制该页",
     ["fork 时完整复制所有内存", "fork 后父子共享同一块可写内存",
      "fork 不分配任何资源"],
     "COW 让 fork 变得廉价（尤其 fork 后立刻 exec 的场景），只有实际发生写操作才复制对应页。这是 fork+exec 成为进程创建标准方式的原因。"),
    ("exec 的作用", "能说明 exec 用新程序替换当前进程映像", [16],
     "https://en.wikipedia.org/wiki/Exec_(system_call)",
     "Linux 中 exec 系列系统调用的效果是？",
     "用新程序替换当前进程的代码段与数据段，进程号不变",
     ["创建新的子进程", "复制当前进程的全部状态", "只加载动态库不换程序"],
     "exec 成功后原程序的代码与数据被替换，从新程序入口开始执行；PID 保持不变。因此 shell 执行命令的典型组合是 fork + exec + wait。"),
    ("IO 多路复用的价值", "能说明单线程可监控大量 fd 的就绪状态", [7],
     "https://en.wikipedia.org/wiki/Epoll",
     "epoll 相比 select 的主要优势是？",
     "不需要每次全量遍历 fd 集合，内核事件通知 + O(1) 取出就绪项",
     ["支持的网络协议更多", "能自动处理业务逻辑", "不需要设置非阻塞"],
     "select 每次调用都要把整个 fd 集合拷进内核并线性扫描；epoll 把注册与等待分离，就绪项通过就绪队列返回，fd 数量大时优势明显。"),
    ("水平触发与边缘触发", "能区分 LT 与 ET 的通知时机", [18],
     "https://en.wikipedia.org/wiki/Epoll",
     "epoll 的边缘触发（ET）模式要求使用者？",
     "必须一次性把数据读干净直到返回 EAGAIN，否则不会再收到通知",
     ["每次只读一个字节", "使用阻塞 fd", "无需关心读取量"],
     "LT（水平触发）只要还有数据就持续通知，安全但可能重复唤醒；ET 只在状态变化时通知一次，必须循环读到 EAGAIN，效率更高但实现更难写对。"),
    ("进程与容器的隔离边界", "能说明容器共享内核、进程是同一内核下的执行单元", [7],
     "https://en.wikipedia.org/wiki/OS-level_virtualization",
     "Linux 容器主要依靠哪两项内核机制实现隔离与资源限制？",
     "namespace（视图隔离）+ cgroups（资源限制）",
     ["虚拟化指令 + 快照", "信号 + 管道", "mmap + COW"],
     "namespace 让进程看到独立的 PID/网络/挂载视图，cgroups 限制 CPU 内存等用量。二者共用宿主内核，因此比虚拟机轻但隔离弱。"),
    ("系统调用的开销", "能说明用户态与内核态切换有成本", [],
     "https://en.wikipedia.org/wiki/System_call",
     "程序频繁调用 read/write 读写小量数据的主要问题是？",
     "每次系统调用都要用户态/内核态切换，固定开销被放大",
     ["系统调用会损坏数据", "系统调用不能并发", "系统调用不支持中文"],
     "切换涉及保存现场、权限级切换与缓存影响，单次成本虽小但百万次调用就很可观。批量读写（如缓冲区）能显著降低调用次数。"),
    ("内存对齐的影响", "能说明未对齐访问可能变慢或出错", [1],
     "https://en.wikipedia.org/wiki/Data_structure_alignment",
     "数据结构中做内存对齐的主要原因是？",
     "CPU 按对齐边界访问内存更高效，部分架构未对齐会直接报错",
     ["为了节省内存", "为了让代码更好看", "为了支持多线程"],
     "对齐可能引入填充字节、反而增加内存占用；换来的是单次访存即可读完，避免跨越缓存行或缓存块。用打包（packed）可以取消对齐但可能变慢。"),
    ("零拷贝的意义", "能说明减少数据在内核与用户态间的搬运", [21],
     "https://en.wikipedia.org/wiki/Zero-copy",
     "发送文件时使用零拷贝（如 sendfile）的核心收益是？",
     "省去数据在内核缓冲区与用户缓冲区之间的来回拷贝",
     ["压缩了文件内容", "让网卡直接访问磁盘", "不需要任何内存"],
     "传统 read+write 要经过「磁盘→内核页缓存→用户缓冲→内核 socket 缓冲→网卡」多次拷贝；sendfile 让数据在内核内部直接流转，减少拷贝与切换。"),
    ("文件系统的 inode 与 dentry", "能说明 inode 存元数据、目录项存名字", [],
     "https://en.wikipedia.org/wiki/Inode",
     "Linux 文件系统中，inode 存放的是？",
     "文件的元数据（权限、大小、数据块位置等），不含文件名",
     ["文件名与目录结构", "文件的完整内容", "进程的打开状态"],
     "文件名在目录项（dentry）里，目录项把名字映射到 inode 号。因此一个 inode 可有多个名字（硬链接），重命名文件不影响 inode。"),
    ("日志式文件系统的一致性", "能说明先写日志再改数据保证崩溃恢复", [24],
     "https://en.wikipedia.org/wiki/Journaling_file_system",
     "日志式文件系统（如 ext4）在写数据前先写日志，主要目的是？",
     "崩溃后能依据日志回放或回滚，使元数据保持一致",
     ["让写入速度更快", "节省磁盘空间", "支持更长的文件名"],
     "直接原地更新若中途断电会留下半个状态。先记日志再改数据，恢复时重放未完成的日志即可，这就是 journaling 的价值。"),
]


def main() -> None:
    kps, ids = [], {}
    chapter = "D3.14"
    for i, (title, stmt, prereq_idx, src, q, right, wrongs, expl) in enumerate(ROWS):
        seq = i + 1
        kp_id = "%s.%d.001" % (chapter, seq)
        ids[seq] = kp_id
        prereqs = [ids[p] for p in prereq_idx if p < seq]   # 强制只引用前序，杜绝自环
        assert all(p != kp_id for p in prereqs), kp_id
        options = [{"id": chr(ord('A') + j), "text": t} for j, t in enumerate([right] + wrongs)]
        pos = (seq * 19 + 11) % 4
        opts = options[:]
        opts[pos], opts[0] = opts[0], opts[pos]
        kps.append({
            "kp_id": kp_id,
            "domain_path": "D3 计算机基础",
            "title": title, "statement": stmt, "target_level": 3, "difficulty": 3,
            "prerequisites": prereqs, "source_ref": src, "sort_order": 800 + i,
            "cards": [{
                "type": "C1", "question": q, "answer": right, "explanation": expl, "difficulty": 3,
                "extra": {"options": opts, "correct_ids": [opts[pos]["id"]]},
            }],
        })
    pkg = {"schema_version": 1, "package_id": "D3-os-advanced-v1", "knowledge_points": kps}
    out = os.path.normpath(os.path.join(os.path.dirname(__file__), "..",
                                        "app", "src", "main", "assets", "content", "d3-os-advanced-v1.json"))
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(pkg, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote d3-os-advanced-v1.json : %d KP" % len(kps))


if __name__ == "__main__":
    main()