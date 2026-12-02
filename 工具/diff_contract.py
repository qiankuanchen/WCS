# -*- coding: utf-8 -*-
"""
diff_contract.py · 契约变更单生成器

作用：把「当前原型导出」与「上次基线快照」做结构化比对，输出可直接交给代码生成 Agent 的变更单。
变更单只描述事实（谁增了字段、谁改了类型），不含主观建议，便于逐条落地。

用法：
    python 工具/diff_contract.py              # 生成变更单
    python 工具/diff_contract.py --json       # 同时输出机器可读 diff.json

产出：
    契约/CHANGELOG-V1.0-WorkBuddy.md         给人看 / 粘给 CodeBuddy
    契约/current/diff.json                  给脚本或 CI 消费

退出码：0 = 无变更；1 = 有变更（便于脚本串联）
"""
import io
import json
import sys
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONTRACT = ROOT / '契约'
CUR = CONTRACT / 'current'
SNAP = CONTRACT / 'snapshot'
LOG = CONTRACT / 'CHANGELOG-V1.0-WorkBuddy.md'

TAG = {'add': '+', 'del': '-', 'mod': '~', 'warn': '!'}


def load(p):
    if not p.exists():
        return None
    return json.loads(io.open(p, encoding='utf-8').read())


def field_index(entity):
    return {(f['en'] or f['cn']): f for f in entity.get('fields', [])}


def diff_entities(old, new):
    out = []
    oe, ne = old.get('entities', {}), new.get('entities', {})
    for name in sorted(set(ne) - set(oe)):
        e = ne[name]
        out.append((TAG['add'], '实体', '%s（%s）' % (name, e['table']),
                    '新增 %d 个字段' % len(e.get('fields', []))))
    for name in sorted(set(oe) - set(ne)):
        out.append((TAG['del'], '实体', '%s（%s）' % (name, oe[name]['table']),
                    '实体已从原型移除，代码侧需确认是否下线'))
    for name in sorted(set(oe) & set(ne)):
        oi, ni = field_index(oe[name]), field_index(ne[name])
        for k in sorted(set(ni) - set(oi)):
            f = ni[k]
            note = 'type=%s%s' % (f['type'], '，enum=%s' % '/'.join(f['enum']) if f.get('enum') else '')
            if not f.get('en'):
                note += '；未映射英文名，请先补 工具/field-map.json'
            out.append((TAG['add'], '字段', '%s.%s（%s）' % (name, k, f['cn']), note))
        for k in sorted(set(oi) - set(ni)):
            f = oi[k]
            out.append((TAG['del'], '字段', '%s.%s（%s）' % (name, k, f['cn']),
                        '原型已删除该列，代码侧需评估数据保留策略'))
        for k in sorted(set(oi) & set(ni)):
            o, n = oi[k], ni[k]
            if not n.get('en'):
                out.append((TAG['warn'], '映射缺失', '%s（%s）' % (k, n['cn']),
                            '字段英文名为空，diff 无法稳定比对，请补映射'))
            if o['type'] != n['type']:
                out.append((TAG['mod'], '类型', '%s.%s' % (name, k),
                            '%s → %s' % (o['type'], n['type'])))
            if bool(o.get('nullable')) != bool(n.get('nullable')):
                out.append((TAG['mod'], '必填', '%s.%s' % (name, k),
                            '%s → %s' % ('选填' if o.get('nullable') else '必填',
                                         '选填' if n.get('nullable') else '必填')))
            oe_, ne_ = set(o.get('enum') or []), set(n.get('enum') or [])
            if ne_ - oe_:
                out.append((TAG['add'], '枚举', '%s.%s' % (name, k),
                            '新增值 ' + '、'.join(sorted(ne_ - oe_))))
            if oe_ - ne_:
                out.append((TAG['del'], '枚举', '%s.%s' % (name, k),
                            '删除值 ' + '、'.join(sorted(oe_ - ne_))))
    return out


def diff_pages(old, new):
    out = []
    op, npg = old.get('pages', {}), new.get('pages', {})
    for pid in sorted(set(npg) - set(op)):
        out.append((TAG['add'], '页面', '%s %s' % (pid, npg[pid].get('title')),
                    '路由 %s' % (npg[pid].get('route') or '未配置')))
    for pid in sorted(set(op) - set(npg)):
        out.append((TAG['del'], '页面', '%s %s' % (pid, op[pid].get('title')), '页面已删除'))
    for pid in sorted(set(op) & set(npg)):
        o, n = op[pid], npg[pid]
        oc = [c['cn'] for c in o.get('columns', [])]
        nc = [c['cn'] for c in n.get('columns', [])]
        for c in nc:
            if c not in oc:
                out.append((TAG['add'], '页面列', '%s %s' % (pid, n.get('title')), '新增列「%s」' % c))
        for c in oc:
            if c not in nc:
                out.append((TAG['del'], '页面列', '%s %s' % (pid, n.get('title')), '删除列「%s」' % c))
        common_o = [c for c in oc if c in nc]
        common_n = [c for c in nc if c in oc]
        if common_o != common_n:
            out.append((TAG['mod'], '列顺序', '%s %s' % (pid, n.get('title')),
                        '前端表格列顺序需调整'))
        of = [f['cn'] for f in o.get('filters', [])]
        nf = [f['cn'] for f in n.get('filters', [])]
        if of != nf:
            out.append((TAG['mod'], '筛选', '%s %s' % (pid, n.get('title')),
                        '%s → %s' % ('/'.join(of) or '无', '/'.join(nf) or '无')))
        if o.get('route') != n.get('route'):
            out.append((TAG['mod'], '路由', pid, '%s → %s' % (o.get('route'), n.get('route'))))
    return out


def markdown(items, old_meta, new_meta):
    now = datetime.now().strftime('%Y-%m-%d %H:%M')
    lines = [
        '# 原型变更单 · %s' % now,
        '',
        '> 由 `工具/diff_contract.py` 自动生成。基线：%s ｜ 当前：%s' % (
            old_meta.get('generatedAt', '—'), new_meta.get('generatedAt', '—')),
        '> 用法：整份贴给代码生成 Agent，指令「按变更单更新后端实体 / DDL / 前端表格列，不做多余重构」。',
        '',
        '## 变更汇总',
        '',
        '| 类型 | 项 | 说明 |',
        '|---|---|---|',
    ]
    for tag, kind, obj, note in items:
        lines.append('| `%s` | %s | %s ｜ %s |' % (tag, kind, obj, note))

    kinds = {}
    for tag, kind, obj, note in items:
        kinds.setdefault(kind, []).append((tag, obj, note))

    lines += ['', '## 分层影响', '']
    order = [('实体', 'DDL / Java 实体 / Mapper'), ('字段', 'DDL ALTER + 实体字段 + DTO'),
             ('类型', '类型映射与校验规则'), ('必填', '校验注解 / 前端 rule'),
             ('枚举', '字典表 / 前端下拉 / 状态机'), ('页面列', '前端表格 columns'),
             ('列顺序', '前端表格 columns 顺序'), ('筛选', '前端筛选控件'),
             ('页面', '路由与菜单'), ('路由', 'router 配置')]
    for kind, impact in order:
        if kind in kinds:
            lines.append('- **%s**（%s）：%d 项' % (kind, impact, len(kinds[kind])))
    lines += ['', '## 建议执行顺序', '',
              '1. 改 DDL（字段 / 类型 / 必填），保留旧列一个版本以便回滚',
              '2. 改后端实体与 DTO，同步 `02_接口契约`',
              '3. 改前端表格列与表单校验',
              '4. 跑 `05_验收用例` 对应场景，确认回归通过', '']
    return '\n'.join(lines)


def main():
    old = load(SNAP / 'entities.json')
    oldp = load(SNAP / 'pages.json')
    new = load(CUR / 'entities.json')
    newp = load(CUR / 'pages.json')

    if new is None or newp is None:
        print('未找到当前导出，请先运行： python 工具/export_contract.py')
        return 2
    if old is None or oldp is None:
        print('未找到基线快照。首次使用请运行： python 工具/export_contract.py --accept')
        return 2

    items = diff_entities(old, new) + diff_pages(oldp, newp)
    if not items:
        print('契约无变更（与基线一致）')
        return 0

    md = markdown(items, old.get('meta', {}), new.get('meta', {}))
    io.open(LOG, 'w', encoding='utf-8').write(md)
    io.open(CUR / 'diff.json', 'w', encoding='utf-8').write(
        json.dumps([{'tag': t, 'kind': k, 'object': o, 'note': n} for t, k, o, n in items],
                   ensure_ascii=False, indent=2))
    print('变更 %d 项 → %s' % (len(items), LOG))
    for t, k, o, n in items[:12]:
        print('  %s %s %s ｜ %s' % (t, k, o, n))
    if len(items) > 12:
        print('  … 其余 %d 项见变更单' % (len(items) - 12))
    return 1


if __name__ == '__main__':
    sys.exit(main())
