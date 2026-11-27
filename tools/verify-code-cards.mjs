/**
 * 内容闸门：校验 C10 代码实现题的「参考解」是否真能通过自己的用例（P4）。
 *
 * 为什么要单独跑：判题在设备上走 WebView，CI/JVM 测不了；
 * 但「参考答案写错」是最伤人的内容 bug（题做了也过不了），
 * 因此用 Node 直接执行参考解 + 逐条用例比对，作为内容入库前的静态闸门。
 *
 * 用法：node tools/verify-code-cards.mjs
 */
import { readFileSync, readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const contentDir = join(here, '..', 'app', 'src', 'main', 'assets', 'content')
const packages = readdirSync(contentDir).filter((f) => f.endsWith('.json')).sort()

let total = 0
let failed = 0

for (const file of packages) {
  const pkg = JSON.parse(readFileSync(join(contentDir, file), 'utf8'))
  for (const kp of pkg.knowledge_points) {
    for (const card of kp.cards) {
      if (card.type !== 'C10') continue
      total++
      const extra = card.extra || {}
      const entry = extra.code_entry
      const tests = extra.test_cases || []
      let failures = []

      let fn
      try {
        // 与 JsHarness 的加载方式一致：以函数返回体的形式取到入口函数
        fn = new Function(`${card.answer}\n;return typeof ${entry} === 'function' ? ${entry} : null;`)()
      } catch (e) {
        failures.push(`参考解语法错误：${e.message}`)
      }
      if (!failures.length && typeof fn !== 'function') {
        failures.push(`参考解没有声明函数 ${entry}`)
      }
      if (!failures.length) {
        tests.forEach((t, i) => {
          let actual
          try {
            actual = fn(...t.args)
          } catch (e) {
            failures.push(`用例 ${i + 1}（${t.name}）抛错：${e.message}`)
            return
          }
          const got = JSON.stringify(actual)
          const want = JSON.stringify(t.expect)
          if (got !== want) {
            failures.push(`用例 ${i + 1}（${t.name}）期望 ${want}，实际 ${got}`)
          }
        })
      }

      // 反向校验：只填模板（不做实现）必须过不了，否则这道题等于白送
      if (typeof fn === 'function') {
        let templateFn
        try {
          templateFn = new Function(`${extra.code_template}\n;return typeof ${entry} === 'function' ? ${entry} : null;`)()
        } catch (e) {
          failures.push(`模板本身就语法错误：${e.message}`)
        }
        if (templateFn && tests.length) {
          const first = tests[0]
          let tplGot
          try {
            tplGot = JSON.stringify(templateFn(...first.args))
          } catch (e) {
            tplGot = `抛错(${e.message})`
          }
          if (tplGot === JSON.stringify(first.expect)) {
            failures.push('未实现的模板居然能过第一条用例，用例设计太弱')
          }
        }
      }

      if (failures.length) {
        failed++
        console.log(`✗ ${pkg.package_id} / ${kp.kp_id} ${kp.title}`)
        failures.forEach((f) => console.log(`    - ${f}`))
      } else {
        console.log(`✓ ${pkg.package_id} / ${kp.kp_id} ${kp.title}（${tests.length} 条用例）`)
      }
    }
  }
}

console.log(`\n共 ${total} 张代码题，失败 ${failed} 张`)
process.exit(failed === 0 ? 0 : 1)
