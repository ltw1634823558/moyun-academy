"""D1.7/D1.8/D1.9: Java / Go / Rust core language chapters.

Source anchors: runoob Java/Go/Rust tutorials.
Each KP has 2 typed cards (C1 single + C3 true/false), all hand-written.
"""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D1 编程语言与语法'

JAVA = [
    ('Java 类与对象', 'Distinguish reference types from primitive types', 3, [
        c1('Java 里 int 和 Integer 的区别是？', ['完全等价', 'int 是基本类型，Integer 是包装对象', 'int 是对象，Integer 是接口', '没有区别'], [1],
           'int 是基本类型（栈上），Integer 是对象（堆上）。自动装箱/拆箱可以互转，但比较用 equals 而非 ==。'),
        c3('Integer 缓存了 -128 到 127 之间的值，因此 Integer.valueOf(127) == Integer.valueOf(127) 为 true。', True,
           '缓存范围内的值复用同一对象，超出范围会新建对象。'),
    ]),
    ('Java 继承与多态', 'Explain dynamic binding and method override rules', 3, [
        c1('方法覆盖（Override）要求子类方法的签名？', ['完全一致（名称+参数+返回类型协变）', '名称不同', '参数不同', '返回类型不同'], [0],
           '方法名、参数列表必须一致，返回类型可协变。@Override 注解可帮助编译器检查。'),
        c3('Java 支持类的多继承（一个类 extends 多个类）。', False,
           'Java 不支持类的多继承，但支持接口的多实现（implements 多个 interface）。'),
    ]),
    ('Java 异常处理', 'Distinguish checked/unchecked exceptions', 3, [
        c1('RuntimeException 属于哪种异常？', ['Checked 异常', 'Unchecked 异常', 'Error', 'IOException'], [1],
           'RuntimeException 及其子类是 Unchecked 异常（编译器不强制 catch），其他 Exception 是 Checked 异常。'),
        c3('finally 块中的代码在 try 或 catch 执行 return 后仍会执行。', True,
           'finally 在方法返回前执行，但 finally 中的 return 会覆盖 try/catch 中的返回值。'),
    ]),
    ('Java 集合框架', 'Choose List/Set/Map for each scenario', 3, [
        c1('需要保持插入顺序且允许重复元素，应该用？', ['HashSet', 'ArrayList 或 LinkedList', 'TreeSet', 'HashMap'], [1],
           'List 保持顺序允许重复；Set 不允许重复；Map 是键值对。'),
        c3('HashMap 在多线程环境下不是线程安全的。', True,
           '并发场景用 ConcurrentHashMap 或 Collections.synchronizedMap。'),
    ]),
    ('Java 泛型', 'Understand type erasure and bounds', 3, [
        c1('Java 泛型的实现机制是？', ['运行时保留类型信息', '编译期类型擦除', '动态代理', '反射注入'], [1],
           'Java 泛型是编译期语法糖，运行时擦除为 Object。'),
        c3('List<String> 和 List<Integer> 在运行时是同一个类型。', True,
           '擦除后都是 List，类型信息只在编译期存在。'),
    ]),
    ('Java Lambda 与 Stream', 'Use Stream for chained data processing', 3, [
        c1('Stream 的 filter/map/collect 中，哪个是终结操作？', ['filter', 'map', 'collect', 'peek'], [2],
           'filter/map/peek 是中间操作（返回 Stream），collect 是终结操作（返回结果）。'),
        c3('Stream 只能遍历一次，重复消费需要重新创建。', True,
           'Stream 是一次性数据管道。'),
    ]),
    ('Java 接口与抽象类', 'Distinguish interface from abstract class usage', 3, [
        c1('Java 8 之后接口可以包含什么？', ['只有抽象方法', '默认方法（default）和静态方法', '实例字段', '构造函数'], [1],
           'Java 8+ 接口可有 default 方法（有实现）和静态方法，但不能有实例字段。'),
        c3('一个类可以同时继承一个抽象类和实现多个接口。', True,
           'Java 是单继承多实现。'),
    ]),
    ('Java 内存模型', 'Distinguish stack, heap and metaspace', 3, [
        c1('对象实例存在哪里？', ['栈', '堆', '方法区', '寄存器'], [1],
           '对象在堆上分配，局部变量（引用）在栈上，类元信息在方法区。'),
        c3('栈内存由垃圾回收器管理，堆内存由操作系统自动释放。', False,
           '正好相反：堆由 GC 管理，栈随线程自动释放。'),
    ]),
    ('Java 注解与反射', 'Explain runtime annotation processing', 3, [
        c1('@Retention(RUNTIME) 表示什么？', ['编译时丢弃', '运行时可通过反射读取', '只在源码中保留', '打包时丢弃'], [1],
           'SOURCE（编译丢弃）、CLASS（字节码保留）、RUNTIME（反射可读）。'),
        c3('反射可以调用私有方法和字段。', True,
           'setAccessible(true) 可以绕过访问控制。'),
    ]),
    ('Java 并发基础', 'Compare synchronized and Lock', 3, [
        c1('synchronized 关键字的作用是？', ['异常处理', '互斥同步（监视器锁）', '内存分配', '线程创建'], [1],
           'synchronized 基于 JVM 监视器锁；Lock 是显式锁，支持超时、公平锁等。'),
        c3('volatile 关键字能保证复合操作（如 i++）的原子性。', False,
           'volatile 只保证可见性，i++ 是读-改-写复合操作，仍需锁或原子类。'),
    ]),
    ('Java IO 与 NIO', 'Compare BIO/NIO/AIO applicability', 3, [
        c1('NIO 的核心改进是？', ['多线程', 'Channel + Buffer + Selector（非阻塞 IO）', '内存映射', '异步回调'], [1],
           'NIO 用 Channel 替代流、Buffer 缓冲、Selector 多路复用。'),
        c3('BIO 在连接数很多时会创建大量线程，资源消耗大。', True,
           '每个连接一个线程的模型在高并发下不可扩展。'),
    ]),
    ('Maven/Gradle 构建', 'Understand dependency management and lifecycle', 2, [
        c1('Maven 的 pom.xml 中 scope=test 表示？', ['编译时依赖', '只在测试时可用，不打包', '运行时依赖', '系统级依赖'], [1],
           'compile（默认）、provided、runtime、test。'),
        c3('SNAPSHOT 版本每次构建都会从仓库拉最新快照。', True,
           'SNAPSHOT 是开发中的不稳定版本。'),
    ]),
    ('Java Stream API', 'Process collections functionally', 3, [
        c1('list.stream().mapToInt(x -> x).sum() 中 mapToInt 的作用是？', ['类型转换', '转为 IntStream 支持求和等原语', '排序', '去重'], [1],
           'mapToInt 返回 IntStream，避免装箱开销。'),
        c3('Stream 的 collect(Collectors.toList()) 总是返回 ArrayList。', True,
           '默认实现是 ArrayList。'),
    ]),
]

GO = [
    ('Go Goroutine', 'Distinguish goroutine from OS thread', 3, [
        c1('Goroutine 的初始栈大小是？', ['8MB（同线程）', '约 2KB 可动态增长', '1MB', '固定 64KB'], [1],
           'goroutine 栈初始约 2KB，按需增长到 GB 级。'),
        c3('goroutine 由 Go 运行时调度，不依赖操作系统线程。', True,
           'M:N 调度模型在用户态管理。'),
    ]),
    ('Go Channel', 'Use channel for goroutine communication', 3, [
        c1('无缓冲 channel 的特点是？', ['发送立即返回', '发送阻塞直到有接收者', '不支持关闭', '自动丢弃'], [1],
           '无缓冲 channel 是同步的。有缓冲 channel 在未满时不阻塞。'),
        c3('关闭已关闭的 channel 会 panic。', True,
           '重复 close 会 panic。'),
    ]),
    ('Go 错误处理', 'Understand explicit error returns', 3, [
        c1('Go 处理错误的标准方式是？', ['try-catch', '返回 error 接口值', 'panic-recover', '抛出异常'], [1],
           'Go 用 (result, error) 多返回值显式传递错误。'),
        c3('panic 应该用于业务逻辑中的可预期错误。', False,
           'panic 用于不可恢复的程序错误；可预期错误用 error 返回。'),
    ]),
    ('Go 接口', 'Understand implicit interface implementation', 3, [
        c1('Go 接口实现的特点是？', ['必须显式声明 implements', '隐式实现（鸭子类型）', '只支持单继承', '必须在接口定义处实现'], [1],
           '类型只需实现接口的所有方法即自动满足接口。'),
        c3('空接口 interface{} 可以持有任意类型的值。', True,
           'interface{} 是空接口，Go 1.18+ 用 any 代替。'),
    ]),
    ('Go 泛型', 'Use type parameters for generic code', 3, [
        c1('Go 泛型的约束（constraint）本质上是？', ['接口', '结构体', '函数', '宏'], [0],
           'Go 泛型约束就是接口，用 ~T 约束底层类型。'),
        c3('Go 泛型是 Go 1.18 引入的，在此之前用 interface{} 加类型断言。', True,
           '类型断言运行时才检查，泛型编译期保证。'),
    ]),
    ('Go 并发模式', 'Control concurrency with sync package', 3, [
        c1('sync.WaitGroup 的作用是？', ['互斥锁', '等待一组 goroutine 完成', '条件变量', '信号量'], [1],
           'Add 计数、Done 减一、Wait 阻塞等零。'),
        c3('sync.Mutex 的 Lock 操作是可重入的。', False,
           'Go 的 Mutex 不可重入，同 goroutine 重复 Lock 会死锁。'),
    ]),
    ('Go 模块', 'Manage Go project dependencies', 3, [
        c1('go.mod 文件的作用是？', ['构建脚本', '声明模块路径和依赖版本', '测试配置', '文档'], [1],
           'go.mod 声明 module 路径和 go 版本；go.sum 存校验和。'),
        c3('Go 模块路径通常与仓库 URL 一致。', True,
           'go get 可以直接按模块路径下载依赖。'),
    ]),
    ('Go 上下文', 'Pass cancellation signals with context', 3, [
        c1('context.WithCancel 的作用是？', ['设置超时', '返回可取消的子 context', '传递参数', '创建 goroutine'], [1],
           'WithCancel 返回子 context 和 cancel 函数。'),
        c3('context 应该作为函数的第一个参数传递。', True,
           'Go 社区约定 ctx 作为首参数。'),
    ]),
]

RUST = [
    ('Rust 所有权', 'Understand ownership transfer rules', 3, [
        c1('Rust 中 String 赋值给另一个变量后，原变量会？', ['仍可使用', '失去所有权（编译报错）', '自动克隆', '变为空'], [1],
           'String 是移动语义：赋值后原变量失效。'),
        c3('Clone 是显式深拷贝，Copy 是隐式按位拷贝（仅限简单类型）。', True,
           '实现了 Copy 的类型赋值时自动复制。'),
    ]),
    ('Rust 借用与生命周期', 'Understand borrow rules and lifetime annotations', 3, [
        c1('同一作用域中，可变借用（&mut T）可以有几个？', ['任意多个', '恰好一个', '两个', '零个'], [1],
           '可变借用独占：同一时间只能有一个。'),
        c3('生命周期标注告诉编译器引用的有效范围，不改变实际生命周期。', True,
           '标注是约束而非控制。'),
    ]),
    ('Rust 错误处理', 'Distinguish panic from Result', 3, [
        c1('可恢复错误应该返回什么？', ['panic!', 'Result<T, E>', 'Option<T>', 'exit(1)'], [1],
           'Result<T, E> 是可恢复错误的标准表示。'),
        c3('问号操作符会自动将 Err 传播给调用方。', True,
           '函数返回 Result 时，问号可在 Err 时提前 return。'),
    ]),
    ('Rust 模式匹配', 'Destructure with match and if let', 3, [
        c1('match 表达式的特点是？', ['只支持 if-else', '必须穷尽所有可能', '只匹配整数', '不支持解构'], [1],
           'match 必须穷尽所有分支（编译器检查）。'),
        c3('match 中可以用下划线作为通配分支捕获剩余所有情况。', True,
           '类似 switch 的 default。'),
    ]),
    ('Rust Trait', 'Define and use traits', 3, [
        c1('Rust 的 trait 类似于？', ['Java 的 class', 'Java 的 interface', 'C 的 struct', 'Python 的 module'], [1],
           'trait 定义方法签名（可有默认实现），类型用 impl 实现。'),
        c3('一个类型可以实现多个 trait。', True,
           'Rust 支持多 trait 实现。'),
    ]),
    ('Cargo 构建', 'Manage projects with Cargo', 3, [
        c1('Cargo.toml 的作用是？', ['构建脚本', '声明依赖和项目元信息', '测试配置', 'CI 配置'], [1],
           '类似 package.json，声明依赖、版本、features。'),
        c3('cargo build 默认编译 debug 版本，--release 编译优化版。', True,
           'debug 含调试信息无优化；release 有优化无调试符号。'),
    ]),
    ('Rust 并发安全', 'Prevent data races with Send/Sync', 3, [
        c1('Rust 如何在编译期防止数据竞争？', ['运行时锁检查', 'Send/Sync trait 加所有权系统', '垃圾回收', '消息队列'], [1],
           '编译器通过所有权和借用规则在编译期排除数据竞争。'),
        c3('Arc<Mutex<T>> 是 Rust 中跨线程共享可变状态的常用组合。', True,
           'Arc 是原子引用计数，Mutex 提供互斥。'),
    ]),
    ('Rust 闭包', 'Understand Fn/FnMut/FnOnce', 3, [
        c1('FnOnce 的特点是？', ['可调用多次', '消费捕获的变量只能调用一次', '需要可变状态', '只能捕获引用'], [1],
           'FnOnce 消耗捕获值，FnMut 可变借用，Fn 只读借用。'),
        c3('move 关键字强制闭包获取捕获变量的所有权。', True,
           '常用于将闭包传给新线程。'),
    ]),
    ('Rust Option 与 Result', 'Handle optional/error values with combinators', 3, [
        c1('Option<T> 的 map 方法的作用是？', ['过滤 None', '对 Some(v) 应用函数返回 Option<U>', '取默认值', '解包'], [1],
           'map(Some(v)) 得到 Some(f(v))；map(None) 得到 None。'),
        c3('unwrap() 在 None/Err 时会 panic。', True,
           'unwrap 是快捷解包，生产代码应用 match 处理所有分支。'),
    ]),
    ('Rust 模块', 'Organize crates and modules', 3, [
        c1('pub 关键字的作用是？', ['声明宏', '将项暴露为公开可访问', '声明函数', '声明类型'], [1],
           '默认私有，pub 公开，pub(crate) 仅 crate 内可见。'),
        c3('一个 crate 可以有多个 module，但只能有一个 lib.rs 或 main.rs。', True,
           'lib.rs 是库入口，main.rs 是二进制入口。'),
    ]),
]

PKG = build_package('D1-langs-v2', DOMAIN, [(7, JAVA), (8, GO), (9, RUST)])
write(PKG, 'd1-langs-v2.json')
