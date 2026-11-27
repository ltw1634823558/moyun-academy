"""runoob 缺口补齐：C/C++、MySQL/SQL、Vue.js、PHP 四个主题。

来源锚点：runoob C 教程、C++ 教程、MySQL 教程、Vue 教程、PHP 教程。
每 KP 两张卡（C1+C3），全手写。
"""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D1 编程语言与语法'

CPP = [
    ('C 指针与数组', 'Distinguish pointer arithmetic from array indexing', 3, [
        c1('int *p; p = arr; 后 p+1 指向哪里？', ['arr[1]', 'arr + sizeof(int)', 'arr + 1 字节', '未定义'], [0],
           '指针算术按类型大小步进：p+1 移动一个 int（通常 4 字节），等价于 arr[1]。'),
        c3('数组名是常量指针，不能对数组名做自增操作。', True,
           'arr++ 是非法的，因为数组名不是变量。'),
    ]),
    ('C 内存管理', 'Use malloc/free correctly', 3, [
        c1('malloc 分配的内存位于？', ['栈', '堆', '全局区', '寄存器'], [1],
           'malloc 从堆分配，必须用 free 释放；栈上用局部变量自动管理。'),
        c3('free 后指针自动变为 NULL。', False,
           'free 不会修改指针值，应手动置 NULL 防止悬垂指针。'),
    ]),
    ('C 结构体与联合', 'Choose between struct and union', 3, [
        c1('union 的所有成员？', ['各有独立内存', '共享同一内存空间', '按需分配', '只读'], [1],
           'union 大小等于最大成员，所有成员共享起始地址；struct 成员各有独立空间。'),
        c3('结构体可以作为函数参数按值传递。', True,
           '但大结构体通常传指针以避免拷贝开销。'),
    ]),
    ('C++ 类与继承', 'Understand class hierarchy in C++', 3, [
        c1('C++ 的 public/private/protected 控制的是？', ['编译顺序', '成员访问权限', '内存大小', '执行效率'], [1],
           'public 外部可访问、private 仅类内、protected 类内+子类。'),
        c3('C++ 支持多重继承，可能导致菱形继承问题。', True,
           '用虚继承（virtual inheritance）解决菱形继承的二义性。'),
    ]),
    ('C++ 模板', 'Write generic code with templates', 3, [
        c1('C++ 模板的实例化发生在？', ['运行时', '编译期', '链接期', '加载期'], [1],
           '编译器为每种使用的类型生成一份代码（单态化）。'),
        c3('函数模板可以重载，编译器根据实参类型选择版本。', True,
           '模板参数推导（template argument deduction）是核心机制。'),
    ]),
    ('C++ STL 容器', 'Choose the right container', 3, [
        c1('需要频繁在头部插入/删除，应该用？', ['vector', 'list', 'array', 'set'], [1],
           'list 是双向链表，头尾插入 O(1)；vector 头插 O(n)。'),
        c3('map 内部用红黑树实现，查找复杂度 O(log n)。', True,
           'unordered_map 用哈希表，平均 O(1) 但无序。'),
    ]),
    ('C++ 智能指针', 'Prevent memory leaks with RAII', 3, [
        c1('unique_ptr 的特点是？', ['共享所有权', '独占所有权，不可复制', '弱引用', '自动扩容'], [1],
           'unique_ptr 独占所有权，可移动不可复制；shared_ptr 共享所有权（引用计数）。'),
        c3('weak_ptr 不增加引用计数，用于打破循环引用。', True,
           '循环引用会导致 shared_ptr 引用计数永不归零，weak_ptr 是解法。'),
    ]),
    ('C++ 右值引用', 'Understand move semantics', 3, [
        c1('std::move 的作用是？', ['移动数据', '将左值转为右值引用（允许移动）', '复制数据', '删除对象'], [1],
           'std::move 本身不移动任何数据，只是标记「可以被移动」。'),
        c3('移动后的对象处于有效但未指定的状态。', True,
           '可以安全销毁或重新赋值，但不应读取其值。'),
    ]),
]

SQL = [
    ('SQL 基础查询', 'Write SELECT queries with WHERE/ORDER BY', 3, [
        c1('SELECT * FROM t WHERE age > 18 ORDER BY name 的执行顺序是？', ['SELECT→WHERE→ORDER BY', 'FROM→WHERE→SELECT→ORDER BY', 'WHERE→SELECT→ORDER BY', '随机'], [1],
           'SQL 逻辑执行顺序：FROM → WHERE → SELECT → ORDER BY。'),
        c3('WHERE 中不能使用 SELECT 里定义的别名。', True,
           '因为 WHERE 在 SELECT 之前执行。'),
    ]),
    ('SQL 聚合与分组', 'Use GROUP BY with aggregate functions', 3, [
        c1('HAVING 和 WHERE 的区别是？', ['没有区别', 'WHERE 过滤行，HAVING 过滤分组', 'WHERE 更快', 'HAVING 先执行'], [1],
           'WHERE 在分组前过滤行，HAVING 在分组后过滤聚合结果。'),
        c3('GROUP BY 后 SELECT 的列必须是分组列或聚合函数。', True,
           'MySQL 的 ONLY_FULL_GROUP_BY 模式强制此规则。'),
    ]),
    ('SQL JOIN 类型', 'Choose the right JOIN', 3, [
        c1('LEFT JOIN 返回的是？', ['两表交集', '左表全部 + 右表匹配行', '右表全部 + 左表匹配行', '两表并集'], [1],
           'LEFT JOIN 保留左表所有行，右表无匹配时补 NULL。'),
        c3('INNER JOIN 只返回两表都匹配的行。', True,
           '不匹配的行被丢弃。'),
    ]),
    ('SQL 索引', 'Understand index types and when to use them', 3, [
        c1('B+ 树索引的查询复杂度是？', ['O(1)', 'O(log n)', 'O(n)', 'O(n log n)'], [1],
           'B+ 树高度低（通常 3-4 层），每层二分查找，整体 O(log n)。'),
        c3('对经常作为 WHERE 条件的列建索引可以加速查询。', True,
           '但索引会降低写入速度并占用空间。'),
    ]),
    ('SQL 事务', 'Understand ACID properties', 3, [
        c1('事务的隔离级别 READ COMMITTED 解决了什么？', ['脏读', '不可重复读', '幻读', '丢失更新'], [0],
           'READ COMMITTED 防脏读；REPEATABLE READ 防不可重复读；SERIALIZABLE 防幻读。'),
        c3('事务回滚（ROLLBACK）会撤销所有未提交的修改。', True,
           'COMMIT 后不可回滚。'),
    ]),
    ('MySQL 存储引擎', 'Compare InnoDB and MyISAM', 3, [
        c1('InnoDB 支持而 MyISAM 不支持的是？', ['全文索引', '事务和外键', '压缩表', '空间索引'], [1],
           'InnoDB 支持事务、行级锁、外键；MyISAM 只有表级锁。'),
        c3('MySQL 5.5+ 默认存储引擎是 InnoDB。', True,
           '因为事务支持和崩溃恢复能力。'),
    ]),
    ('SQL 子查询', 'Write subqueries and CTEs', 3, [
        c1('相关子查询的特点是？', ['只执行一次', '外层每行都执行一次', '不引用外层列', '总是更快'], [1],
           '相关子查询引用外层列，每行执行一次；非相关子查询只执行一次。'),
        c3('WITH 子句（CTE）可以提高复杂查询的可读性。', True,
           'CTE 可以被多次引用，比嵌套子查询更清晰。'),
    ]),
    ('SQL 优化', 'Optimize slow queries', 3, [
        c1('EXPLAIN 命令的作用是？', ['执行查询', '显示查询执行计划', '优化索引', '分析表结构'], [1],
           'EXPLAIN 显示查询如何使用索引、扫描行数等，是调优起点。'),
        c3('SELECT * 会增加网络传输和内存开销，应只选需要的列。', True,
           '尤其在大表上，避免不必要的数据传输。'),
    ]),
]

VUE = [
    ('Vue 组件基础', 'Create and compose components', 3, [
        c1('Vue 组件的 data 必须是函数而不是对象，原因是？', ['性能更好', '每个实例独立数据，避免共享状态', '语法要求', '支持异步'], [1],
           '如果 data 是对象，所有实例共享同一数据；函数返回新对象保证隔离。'),
        c3('Vue 组件可以通过 props 向子组件传递数据。', True,
           'props 是单向数据流：父→子。'),
    ]),
    ('Vue 响应式原理', 'Understand reactive data binding', 3, [
        c1('Vue 3 的响应式基于什么实现？', ['Object.defineProperty', 'Proxy', '脏检查', '轮询'], [1],
           'Vue 3 用 Proxy 拦截对象操作，解决了 Vue 2 无法检测新增/删除属性的问题。'),
        c3('Vue 3 中 ref() 用于基本类型响应式，reactive() 用于对象。', True,
           'ref 返回 .value，reactive 直接代理对象。'),
    ]),
    ('Vue 生命周期', 'Know the component lifecycle hooks', 3, [
        c1('DOM 挂载完成后调用的钩子是？', ['created', 'mounted', 'updated', 'destroyed'], [1],
           'mounted 在 DOM 渲染完成后调用，适合操作 DOM 或发请求。'),
        c3('created 时 DOM 还未渲染，不能操作 DOM。', True,
           'created 适合初始化数据。'),
    ]),
    ('Vue 计算属性与侦听', 'Use computed and watch', 3, [
        c1('computed 和 methods 的区别是？', ['没有区别', 'computed 有缓存，依赖不变时不重新计算', 'methods 更快', 'computed 不能有参数'], [1],
           'computed 基于响应式依赖缓存；methods 每次渲染都调用。'),
        c3('watch 适合执行副作用（如发请求），computed 适合派生数据。', True,
           '选择依据：纯计算用 computed，有副作用用 watch。'),
    ]),
    ('Vue 路由', 'Set up client-side routing', 3, [
        c1('Vue Router 的 $route 和 $router 的区别是？', ['没有区别', '$route 是路由信息对象，$router 是路由实例', '$route 是实例', '$router 是信息'], [1],
           '$route.path/query/params 是当前路由信息；$router.push/replace 是导航方法。'),
        c3('路由懒加载（动态 import）可以减少首屏 JS 体积。', True,
           'const Home = () => import("./Home.vue")。'),
    ]),
    ('Vue 状态管理', 'Manage global state with Pinia', 3, [
        c1('Pinia 相比 Vuex 的优势是？', ['更复杂', '更简洁的 API + TypeScript 支持更好', '更慢', '不支持模块'], [1],
           'Pinia 去掉了 mutations，用 store + state + getters + actions，更直观。'),
        c3('Pinia 的 store 可以在组件外使用（如路由守卫）。', True,
           'Vuex 必须通过 this.$store 访问。'),
    ]),
    ('Vue 组件通信', 'Pass data between components', 3, [
        c1('父传子用什么？', ['emit', 'props', 'provide/inject', 'eventBus'], [1],
           'props 父→子；emit 子→父；provide/inject 跨多层；Pinia 全局。'),
        c3('v-model 是 :modelValue + @update:modelValue 的语法糖。', True,
           '用于双向绑定。'),
    ]),
    ('Vue 组合式 API', 'Use Composition API for logic reuse', 3, [
        c1('setup() 中 return 的变量在模板中？', ['不需要 return', '可以直接使用', '需要 this.$data', '需要 ref 包裹'], [1],
           'setup() 返回的对象自动暴露给模板。'),
        c3('生命周期钩子在 setup() 中需要用 onMounted 等导入。', True,
           '不再用 this.onMounted，而是 import { onMounted } from "vue"。'),
    ]),
]

PHP = [
    ('PHP 变量与类型', 'Understand PHP type juggling', 3, [
        c1('PHP 中 "1" == 1 的结果是？', ['false', 'true', '报错', '类型错误'], [1],
           'PHP 是弱类型，== 会做类型转换（type juggling）；=== 才严格比较类型和值。'),
        c3('PHP 变量名以 $ 开头。', True,
           '如 $name = "hello"。'),
    ]),
    ('PHP 数组', 'Work with indexed and associative arrays', 3, [
        c1('PHP 的 array_combine 的作用是？', ['合并数组', '用一个数组做键、另一个做值', '排序', '去重'], [1],
           'array_combine(keys, values) 创建关联数组。'),
        c3('PHP 关联数组等价于其他语言的字典/Map。', True,
           '$person = ["name" => "Tom", "age" => 25]。'),
    ]),
    ('PHP 表单处理', 'Handle form submission securely', 3, [
        c1('$_GET 和 $_POST 的区别是？', ['没有区别', 'GET 参数在 URL 中，POST 在请求体中', 'GET 更安全', 'POST 更快'], [1],
           'GET 有长度限制、可缓存、可书签；POST 无长度限制、不缓存。'),
        c3('处理用户输入前必须做过滤和转义，防止 XSS 和 SQL 注入。', True,
           'htmlspecialchars() 和 prepared statements。'),
    ]),
    ('PHP 文件包含', 'Include and require files', 3, [
        c1('include 和 require 的区别是？', ['没有区别', 'include 失败只警告，require 失败致命错误', 'require 更快', 'include 只能用一次'], [1],
           'require 用于必需文件（如配置），include 用于可选文件。'),
        c3('_once 后缀防止重复包含同一文件。', True,
           'require_once / include_once 避免函数重定义。'),
    ]),
    ('PHP 面向对象', 'Use classes and objects in PHP', 3, [
        c1('PHP 中 parent:: 的作用是？', ['调用自身方法', '调用父类方法', '创建实例', '静态调用'], [1],
           'parent::method() 调用父类实现，用于扩展而非覆盖。'),
        c3('PHP 支持接口（interface）和抽象类（abstract class）。', True,
           '接口用 implements，抽象类用 extends。'),
    ]),
    ('PHP 会话管理', 'Manage user sessions', 3, [
        c1('session_start() 的作用是？', ['创建 Cookie', '开启或恢复会话', '销毁会话', '加密数据'], [1],
           'session_start() 开始会话，$_SESSION 用于存取数据。'),
        c3('session_destroy() 销毁所有会话数据。', True,
           '常用于退出登录。'),
    ]),
]

PKG = build_package('runoob-gaps-v1', DOMAIN, [(10, CPP), (11, SQL), (12, VUE), (13, PHP)])
write(PKG, 'runoob-gaps-v1.json')
