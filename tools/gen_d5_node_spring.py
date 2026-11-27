"""D5.5/D5.6: Node.js / Spring chapters. Source: runoob Node.js & Java Spring."""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D5 后端与架构'

NODE = [
    ('Node.js 事件循环', 'Understand the event loop phases', 3, [
        c1('Node.js 事件循环的 timers 阶段做什么？', ['处理回调', '执行 setTimeout/setInterval 回调', 'IO 操作', '关闭回调'], [1],
           'timers 阶段执行到期的定时器回调；随后是 pending callbacks、poll、check、close。'),
        c3('setImmediate 的执行时机在 setTimeout(fn, 0) 之前。', False,
           '取决于执行上下文：在 I/O 回调中 setImmediate 先执行；在主模块中 setTimeout 先执行。'),
    ]),
    ('Express 框架', 'Build web APIs with Express', 3, [
        c1('Express 中间件的执行顺序是？', ['乱序', '按注册顺序依次执行', '后注册先执行', '随机'], [1],
           '中间件按 app.use() 注册顺序执行，每个中间件调用 next() 进入下一个。'),
        c3('Express 的路由参数可以用 req.params 获取。', True,
           '如 /user/:id 中的 id 通过 req.params.id 获取。'),
    ]),
    ('Node.js 异步编程', 'Master callbacks, promises and async/await', 3, [
        c1('async/await 的本质是？', ['新线程', 'Generator + Promise 的语法糖', '回调嵌套', '事件监听'], [1],
           'async 函数返回 Promise，await 暂停执行等 Promise resolve。'),
        c3('Promise.all 中有一个 reject 就会立即返回 reject。', True,
           'Promise.all 短路失败；Promise.allSettled 等待全部完成。'),
    ]),
    ('Node.js 流', 'Process data efficiently with streams', 3, [
        c1('Node.js 流的四种类型不包括？', ['Readable', 'Writable', 'Duplex', 'Cacheable'], [3],
           'Readable/Writable/Duplex/Transform 四种。'),
        c3('流适合处理大文件，因为它按块处理而非一次性加载到内存。', True,
           '管道 pipe() 可以连接流并处理背压。'),
    ]),
    ('Node.js REST API 设计', 'Design RESTful APIs', 3, [
        c1('REST 中 GET /users/123 表示什么？', ['创建用户', '获取 ID 为 123 的用户', '删除用户', '更新用户'], [1],
           'GET 读取、POST 创建、PUT/PATCH 更新、DELETE 删除。'),
        c3('REST API 应该用 HTTP 状态码表达结果（200 成功、404 未找到等）。', True,
           '状态码是 HTTP 语义的一部分。'),
    ]),
    ('Node.js 数据库连接', 'Connect to databases from Node.js', 3, [
        c1('连接池的主要优势是？', ['加密数据', '复用数据库连接减少开销', '自动备份', '数据压缩'], [1],
           '创建连接开销大，池化复用可显著降低延迟和资源消耗。'),
        c3('ORM 可以减少手写 SQL 但可能引入性能问题。', True,
           '复杂查询时 ORM 生成的 SQL 可能不是最优。'),
    ]),
    ('Node.js 环境变量', 'Manage configuration securely', 3, [
        c1('敏感配置（如数据库密码）应该？', ['硬编码在源码中', '通过环境变量注入', '写在前端 JS 中', '存 JSON 文件入库'], [1],
           '环境变量/密钥管理服务注入，不进版本控制。'),
        c3('process.env 可以读取环境变量。', True,
           'dotenv 包可以从 .env 文件加载。'),
    ]),
]

SPRING = [
    ('Spring IoC 与 DI', 'Understand inversion of control and dependency injection', 3, [
        c1('IoC（控制反转）的核心思想是？', ['自己创建依赖对象', '由容器负责创建和注入依赖', '手动装配', '静态方法调用'], [1],
           '对象不自己 new 依赖，而是声明需要什么，容器负责创建和注入。'),
        c3('@Autowired 默认按类型注入，多个同类型 bean 时按名称匹配。', True,
           '可用 @Qualifier 指定 bean 名称。'),
    ]),
    ('Spring AOP', 'Cross-cutting concerns with aspects', 3, [
        c1('Spring AOP 的典型应用场景是？', ['业务逻辑', '日志、事务、权限等横切关注点', '数据建模', 'UI 渲染'], [1],
           'AOP 把日志、事务等与业务无关但到处要用的代码抽成切面。'),
        c3('Spring AOP 基于动态代理，只能拦截 Spring 管理的 bean 的方法。', True,
           '基于 JDK 动态代理或 CGLIB。'),
    ]),
    ('Spring Boot', 'Bootstrap Spring applications quickly', 3, [
        c1('Spring Boot 的核心优势是？', ['更安全', '约定优于配置，快速启动', '更好的 UI', '更强的 ORM'], [1],
           '自动配置 + 起步依赖 + 内嵌服务器，减少样板配置。'),
        c3('@SpringBootApplication 等价于 @Configuration + @EnableAutoConfiguration + @ComponentScan。', True,
           '这是一个组合注解。'),
    ]),
    ('Spring REST 控制器', 'Build REST APIs with Spring MVC', 3, [
        c1('@RestController 和 @Controller 的区别是？', ['没有区别', '@RestController 自动序列化返回值为 JSON', '@Controller 更快', '@RestController 不支持视图'], [1],
           '@RestController = @Controller + @ResponseBody，自动将返回值序列化为 JSON。'),
        c3('@PathVariable 从 URL 路径中提取参数。', True,
           '如 /users/{id} 中的 id 通过 @PathVariable 获取。'),
    ]),
    ('Spring 数据访问', 'Access databases with Spring Data', 3, [
        c1('Spring Data JPA 的核心优势是？', ['手写 SQL', '接口方法名自动派生查询', '不需要数据库', '自动备份'], [1],
           '定义 findByEmail(String email) 即自动生成查询，无需写 SQL。'),
        c3('@Transactional 注解可以声明式管理事务。', True,
           '方法级事务管理，回滚规则可通过 rollbackFor 配置。'),
    ]),
    ('Spring 安全', 'Secure applications with Spring Security', 3, [
        c1('Spring Security 的核心组件是？', ['Filter Chain', 'Servlet', 'JSP', 'Bean'], [0],
           '基于 Servlet Filter 链，每个请求经过认证和授权过滤器。'),
        c3('BCrypt 是 Spring Security 默认推荐的密码哈希算法。', True,
           'BCrypt 是自适应慢哈希，抗暴力破解。'),
    ]),
    ('Spring 配置管理', 'Manage configuration profiles', 3, [
        c1('Spring Profile 的作用是？', ['用户权限', '按环境加载不同配置（dev/test/prod）', '代码分包', '缓存策略'], [1],
           'application-dev.yml/application-prod.yml 等按 profile 激活。'),
        c3('Spring Cloud Config 可以集中管理微服务配置。', True,
           '配置中心支持动态刷新。'),
    ]),
]

PKG = build_package('D5-node-spring-v2', DOMAIN, [(5, NODE), (6, SPRING)])
write(PKG, 'd5-node-spring-v2.json')
