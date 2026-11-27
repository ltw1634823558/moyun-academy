"""D1.6 标准库与数据操作：补齐 runoob Python3 教程覆盖、但现有 D1.1 未覆盖的部分。

来源说明（每条 KP 的 source_ref 指向对应 runoob 页面）：
  字符串/列表/元组/字典/集合/文件/异常/日期/JSON/正则 —— runoob Python3 教程对应章节。
题目全部自写，不抄录原文；每条 KP 两张题型错开的卡。
"""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D1 编程语言与语法'

CH6 = [
    ('字符串格式化', '能区分 % 格式化、format 与 f-string 的适用场景', 2, [
        c1('Python 3.6+ 中可读性最好、推荐优先使用的字符串格式化方式是？', ['% 运算符', 'str.format()', 'f-string', '字符串拼接 +'], [2],
           'f-string 在字面量内直接嵌入表达式，可读性与写法都优于前两者；% 和 format 仍在需要模板复用时有用。'),
        c3('f-string 里可以写任意表达式，包括函数调用与条件表达式。', True,
           'f"{x if x>0 else -x}" 是合法的，表达式在运行时求值后插入。'),
    ]),
    ('字符串常用方法', '能选对 strip/split/replace/join 等常用方法', 3, [
        c1('把列表 ["a","b","c"] 拼成 "a-b-c"，正确写法是？', ['"-".join(lst)', 'lst.join("-")', '"-".concat(lst)', 'str.join(lst, "-")'], [0],
           'join 是 str 的方法，分隔符在左、可迭代对象在括号内；这是最常写反的一个 API。'),
        c3('str.strip() 不带参数时去除首尾所有空白字符，而不是只去空格。', True,
           '无参 strip 等价于去除首尾的 \t\n\r 等全部空白；要只去空格需显式传 " "。'),
    ]),
    ('列表推导式与生成器表达式', '能根据内存与惰性需求选择两者', 3, [
        c1('需要把一个很大的范围逐个处理、且只遍历一次时，应优先用？', ['列表推导式', '生成器表达式', 'map 返回列表', 'while 循环手动 append'], [1],
           '生成器表达式惰性求值，不一次性占用整份内存；列表推导式会立即构建完整列表。'),
        c3('列表推导式里可以写 if 过滤，也可以写 if-else 做值选择，两者位置不同。', True,
           '过滤 [x for x in xs if c(x)] 放后面；值选择 [a if c else b for x in xs] 放前面。'),
    ]),
    ('元组与命名元组', '能说明元组的不可变语义与解包用途', 2, [
        c1('函数返回多个值实际上返回的是？', ['一个列表', '一个元组', '一个字典', '两个独立返回值'], [1],
           'Python 用元组打包多返回值，调用方再用解包接住；这也是元组最常用的场景之一。'),
        c3('元组可以作为字典的键，列表不行。', True,
           '字典键必须可哈希，元组不可变因此可哈希（元素也都可哈希时）；列表可变不可哈希。'),
    ]),
    ('字典的遍历与更新', '能区分遍历键、值与项，以及合并字典的几种写法', 3, [
        c1('遍历字典同时拿到键和值，标准写法是？', ['for k in d:', 'for k, v in d.items():', 'for v in d.values():', 'for k, v in d:'], [1],
           'items() 返回键值对；直接 for k in d 只遍历键。'),
        c3('d.update(other) 会用 other 覆盖 d 中同名键的值。', True,
           'update 是原地合并，后面的值覆盖前面的；要保留左侧可用 {**d, **other} 但要明确顺序。'),
    ]),
    ('集合运算', '能用集合做去重与交并差', 2, [
        c1('求两个列表的公共元素（去重），最直接的写法是？', ['list(set(a) & set(b))', 'list(set(a) | set(b))', 'list(set(a) - set(b))', 'list(a + b)'], [0],
           '& 是交集；| 并集；- 差集。集合运算天然去重。'),
        c3('set 的元素必须可哈希，因此不能把列表放进集合。', True,
           '列表可变不可哈希；需要放复合元素时用元组。'),
    ]),
    ('文件读写与 with', '能用 with 安全读写文件', 3, [
        c1('打开文件推荐使用 with 语句的主要原因是？', ['写起来更短', '退出代码块时自动关闭文件，异常也不泄漏句柄', '读取速度更快', '支持二进制模式'], [1],
           'with 是上下文管理器，无论正常结束还是抛异常都会调用 __exit__ 关闭文件。'),
        c3('open 的编码参数不指定时，会使用平台默认编码，跨平台可能不一致。', True,
           'Windows 默认 GBK、Linux 默认 UTF-8，读写中文时会踩坑；应显式指定 encoding="utf-8"。'),
    ]),
    ('异常处理的粒度', '能判断该捕获具体异常而不是裸 except', 3, [
        c1('下列写法中最应该避免的是？', ['except ValueError:', 'except (KeyError, IndexError):', 'except Exception:', 'except:  （裸 except）'], [3],
           '裸 except 会吞掉包括 KeyboardInterrupt、SystemExit 在内的所有异常，掩盖真实缺陷；至少写 Exception。'),
        c3('finally 块无论是否发生异常都会执行。', True,
           '这是释放资源、记录日志的可靠位置；即使 try 中 return，finally 也会执行。'),
    ]),
    ('JSON 序列化', '能区分 dumps/loads 与 dump/load', 3, [
        c1('把 Python 对象转成 JSON 字符串用哪个函数？', ['json.dump', 'json.dumps', 'json.load', 'json.loads'], [1],
           '带 s 的 dumps/loads 操作字符串；不带的 dump/load 操作文件对象。'),
        c3('json.dumps 默认无法序列化 datetime 对象。', True,
           '需要传 default=str 或自定义 encoder，否则抛 TypeError。'),
    ]),
    ('日期与时间基础', '能说明 datetime 与 timestamp 的转换要点', 3, [
        c1('把带时区的 datetime 转成 UTC 时间戳，应使用？', ['dt.timestamp() 直接调用即可，与系统时区无关', 'dt.astimezone(timezone.utc).timestamp()', 'dt.strftime("%s")', 'dt.isoformat()'], [1],
           '先显式转 UTC 再取时间戳，避免受本机时区影响；naive datetime 的 timestamp 依赖系统时区。'),
        c3('datetime.now() 返回的是本地时间，且不带时区信息。', True,
           '要带时区用 datetime.now(timezone.utc)；naive 与 aware 混用比较会抛 TypeError。'),
    ]),
    ('正则表达式基础', '能写出常用匹配与分组提取', 3, [
        c1('从字符串中提取所有数字，最合适的写法是？', ['re.match(r"\\d+", s)', 're.findall(r"\\d+", s)', 're.search(r"\\d+", s)', 's.split("\\d")'], [1],
           'findall 返回全部非重叠匹配；match 只从开头匹配一次，search 只找第一个。'),
        c3('正则的贪婪匹配默认会尽可能多匹配，加 ? 可变为非贪婪。', True,
           'r"<.+>" 会匹配到最后一个 >；r"<.+?>" 只匹配到第一个 >。'),
    ]),
    ('解包与星号', '能用 * 做参数收集与序列拆解', 3, [
        c1('def f(*args) 中 args 的类型是？', ['list', 'tuple', 'dict', 'set'], [1],
           '*args 收集成元组；**kwargs 收集成字典。'),
        c3('a, *rest = [1,2,3,4] 执行后 rest 是 [2,3,4]。', True,
           '星号解包把剩余元素收进列表，这在解构变长序列时很有用。'),
    ]),
    ('深浅拷贝的实用判断', '能判断何时必须 deepcopy', 3, [
        c1('对嵌套列表 a = [[1,2],[3]] 执行 b = a.copy() 后修改 b[0][0]，a 会怎样？', ['不受影响', '跟着改变，因为内层列表仍是同一个对象', '报错', 'a 变成空列表'], [1],
           '浅拷贝只复制外层容器，内层元素仍是引用；需要完全独立必须 deepcopy。'),
        c3('不可变对象（如整数、字符串、元组）的深拷贝没有额外收益。', True,
           '不可变对象无法被原地修改，共享引用是安全的。'),
    ]),
    ('迭代协议与 for 的本质', '能说明 for 循环如何工作', 3, [
        c1('for x in obj 实际依赖对象的哪个方法？', ['__getitem__ 或 __iter__', '__next__', '__len__', '__contains__'], [0],
           'for 先调 __iter__ 拿到迭代器，再反复调它的 __next__ 直到 StopIteration。'),
        c3('实现了 __iter__ 的对象是可迭代对象，实现了 __next__ 的对象是迭代器。', True,
           '迭代器本身也可迭代（__iter__ 返回自身），因此可以放进 for。'),
    ]),
    ('常用内置函数', '能选对 map/filter/sorted/zip 等内置工具', 2, [
        c1('按某个键排序字典列表，正确写法是？', ['sorted(lst, key=lambda d: d["k"])', 'lst.sort(key=d["k"])', 'sorted(lst, d["k"])', 'lst.sorted(key="k")'], [0],
           'sorted 返回新列表且接受 key 函数；list.sort 是原地排序，且 key 必须是可调用对象。'),
        c3('zip 在长度不等的可迭代对象上会以最短的为准截断。', True,
           '需要保留全部时用 itertools.zip_longest。'),
    ]),
    ('虚拟环境与依赖', '能说明 venv 与 pip 的基本用法', 2, [
        c1('为项目创建独立 Python 环境，标准库提供的工具是？', ['pip', 'venv', 'virtualenvwrapper', 'conda'], [1],
           'venv 是标准库自带；virtualenv/conda 是第三方工具。'),
        c3('把依赖固定到 requirements.txt 有助于在不同机器上复现环境。', True,
           '宽松版本约束会漂移，应锁定版本（或使用 lock 文件）。'),
    ]),
    ('模块搜索路径', '能解释 import 的查找顺序', 3, [
        c1('Python 导入模块时最先查找的位置通常是？', ['当前工作目录始终最先', 'sys.path 中各路径按顺序', 'site-packages 始终最先', '环境变量 PYTHONHOME'], [1],
           'import 按 sys.path 顺序查找；脚本所在目录通常被插到最前，这也解释了同名文件覆盖标准库的陷阱。'),
        c3('自定义模块与标准库同名时，可能覆盖标准库模块导致诡异问题。', True,
           '这也是不要用 json.py、random.py 这类名字做自己文件的原因。'),
    ]),
    ('可变默认参数的陷阱', '能识别并避免 def f(x=[]) 的共享状态', 3, [
        c1('def f(x=[]): x.append(1); return x 连续调用两次 f() 的结果是？', ['[1] 与 [1]', '[1] 与 [1,1]', '[1] 与 [2]', '报错'], [1],
           '默认参数在函数定义时求值一次，列表被所有调用共享，因此累积。'),
        c3('用 None 作默认值、在函数体内再创建可变对象，可以避免上述问题。', True,
           'def f(x=None): x = x or [] 是标准写法。'),
    ]),
    ('作用域 LEGB', '能说明名字查找顺序', 3, [
        c1('Python 查找变量名的顺序是？', ['Local → Enclosing → Global → Built-in', 'Global → Local → Enclosing', 'Built-in → Global → Local', '按照定义顺序'], [0],
           'LEGB 规则；要修改外层变量需用 nonlocal/global 声明。'),
        c3('在函数内给同名变量赋值会让它变成局部变量，即使外层有同名全局变量。', True,
           '这是 UnboundLocalError 的常见来源；要读全局就直接读，要写就必须 global 声明。'),
    ]),
    ('生成器与惰性求值', '能说明 yield 的执行流', 3, [
        c1('含 yield 的函数被调用时，第一次执行发生在？', ['调用时立即执行完', '第一次 next() 时执行到第一个 yield', 'import 时', '永不执行'], [1],
           '调用只创建生成器对象；首次 next 才从头执行到第一个 yield 并暂停。'),
        c3('生成器函数里的 return 值会作为 StopIteration 的 value 暴露出来。', True,
           '常规遍历拿不到它，需要捕获 StopIteration 或使用 yield from 才能取到。'),
    ]),
    ('装饰器的执行顺序', '能判断多个装饰器的叠加顺序', 4, [
        c1('@A  @B  def f() 等价于？', ['A(B(f))', 'B(A(f))', 'A(f); B(f)', 'f(A); f(B)'], [0],
           '装饰器自下而上应用：先 B 包一层，再 A 包外层。'),
        c3('functools.wraps 用于保留被装饰函数的 __name__ 与 __doc__。', True,
           '不加会丢失元信息，影响日志与文档生成。'),
    ]),
    ('上下文管理器自定义', '能写 __enter__/__exit__ 或用 contextlib', 4, [
        c1('自定义上下文管理器需要实现哪两个方法？', ['__init__ 与 __del__', '__enter__ 与 __exit__', '__iter__ 与 __next__', '__get__ 与 __set__'], [1],
           '进入 with 块调用 __enter__，退出时调用 __exit__；__exit__ 返回 True 可吞掉异常。'),
        c3('contextlib.contextmanager 可以把一个生成器函数直接变成上下文管理器。', True,
           'yield 之前是进入逻辑，yield 之后是退出逻辑，需要 try/finally 保证清理。'),
    ]),
    ('类型注解的运行期作用', '能说明注解不影响运行但可被检查', 3, [
        c1('函数上的类型注解在运行期会做什么？', ['强制类型检查，不符就抛异常', '只存进 __annotations__，不做任何检查', '自动做类型转换', '生成文档并打印'], [1],
           'Python 注解默认只是元数据；检查靠 mypy/pyright 这类静态工具或显式校验。'),
        c3('from __future__ import annotations 会让注解以字符串形式保存，避免前向引用问题。', True,
           '这也让 3.10 才支持的写法在更低版本上能被解析（但仍需运行时兼容）。'),
    ]),
    ('编码与字节串', '能区分 str 与 bytes 及编解码边界', 3, [
        c1('把 bytes 转成 str 用哪个方法？', ['encode()', 'decode()', 'str()', 'bytes()'], [1],
           'bytes.decode(encoding) 得到 str；str.encode(encoding) 得到 bytes。写反是最常见错误。'),
        c3('一个字符串的字符数与其编码后的字节数通常不相等。', True,
           'UTF-8 下一个汉字占 3 字节，len("中") 是 1，len("中".encode()) 是 3。'),
    ]),
    ('性能与复杂度直觉', '能判断常见操作的复杂度量级', 3, [
        c1('在 Python list 头部插入元素（insert(0, x)）的复杂度是？', ['O(1)', 'O(log n)', 'O(n)', 'O(n log n)'], [2],
           'list 是连续数组，头部插入要整体后移；需要频繁头插用 collections.deque。'),
        c3('in 操作在 list 上是 O(n)，在 set/dict 上是平均 O(1)。', True,
           '这是把列表改写成集合来做存在性判断的最常见性能收益来源。'),
    ]),
]

PKG = build_package('D1-stdlib-v1', DOMAIN, [(6, CH6)])
write(PKG, 'd1-stdlib-v1.json')
