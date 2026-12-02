# -*- coding: utf-8 -*-
"""
export_contract.py · 原型 → 契约 导出器

作用：把原型数据层（prototype_data.py）里的「页面列 / 枚举 / 表单字段」导出成机器可读的契约，
供代码侧（Java 实体、Vue 表格列与校验）消费。原型 HTML 只是渲染结果，不作为代码输入。

用法：
    python 工具/export_contract.py            # 导出当前契约到 契约/current/
    python 工具/export_contract.py --accept   # 导出并把当前版本记为基线快照

产出：
    契约/current/entities.json   实体与字段（含中文名、英文名、类型、枚举、必填）
    契约/current/pages.json      页面 → 路由 / 表格列 / 筛选 / 表单
    契约/current/unmapped.json   未在 field-map 命中的列（需人工补映射）

约定：
    - 字段英文名来自 工具/field-map.json；未命中时 en=null，并在 unmapped.json 列出
    - 列类型 → 字段类型推断规则见 TYPE_MAP；数值列按列名关键字细分 int / decimal
    - 只导出「数据类」列，跳过操作列（op）与勾选列（check）
"""
import io
import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TEMP = ROOT / '.workbuddy' / 'temp'
sys.path.insert(0, str(TEMP))

import prototype_data as D  # noqa: E402


def optional_field(label):
    """备注类字段非必填，其余按必填处理（与 render_prototype._optional_field 同口径）"""
    return "备注" in str(label).replace(" ", "")

CONTRACT = ROOT / '契约'
CUR = CONTRACT / 'current'
SNAP = CONTRACT / 'snapshot'
TOOL = ROOT / '工具'

# 列类型 → 字段类型
TYPE_MAP = {
    'key': 'string', 'text': 'string', 'num': 'number', 'bar': 'int',
    'status': 'enum', 'level': 'enum', 'sev': 'enum',
}
# 只有带小数的物理量用 decimal，其余数值列一律 int（层 / 列 / 箱数 / 台数 都是整数）
DECIMAL_HINT = ['(kw)', '(v)', '(a)', '功率', '电压', '电流', '面积', '载重']
# 页面 → 实体（表名/主键）。未列出的页面只导出页面配置，不产实体。
# (实体名, 表名, 主键, 跳过列集合)；跳过列 = 前端派生展示，不入库
PAGE_ENTITY = {
    'P21': ('warehouse', 't_warehouse', 'code', set()),
    'P22': ('zone', 't_zone', 'code', set()),
    'P24': ('shelf', 't_shelf', 'code', set()),
    'P06': ('location', 't_location', 'code', set()),
    # 作业点绑定与库位台账同表：作业点名称 / 绑定状态为 join 派生，库位台账里已有层列
    'P28': ('location', 't_location', 'code', {'作业点名称', '绑定状态', '层 / 列'}),
    'P11': ('pile', 't_pile', 'code', set()),
    'P25': ('pile_type', 't_pile_type', 'code', set()),
    'P04': ('robot', 't_robot', 'code', set()),
    'P12': ('robot_model', 't_robot_model', 'code', set()),
    'P09': ('map_version', 't_map_version', 'id', set()),
    'P08': ('stock', 't_stock', 'loc_code', set()),
    'P23': ('shelf_model', 't_shelf_model', 'code', set()),
}
# 页面 → 路由（前端）
ROUTE = {
    'P21': '/master/warehouse', 'P22': '/master/zone', 'P24': '/master/shelf',
    'P06': '/master/location', 'P28': '/master/location-bind', 'P11': '/device/pile',
    'P25': '/device/pile-type', 'P04': '/device/robot', 'P12': '/device/robot-model',
    'P09': '/map/version', 'P08': '/master/stock', 'P23': '/master/shelf-model',
    'P14': '/map/editor', 'P01': '/task/pool', 'P15': '/task/robot-task',
    'P03': '/log/operation', 'P29': '/log/robot-report',
}


def load_field_map():
    f = TOOL / 'field-map.json'
    if not f.exists():
        return {}
    return json.loads(io.open(f, encoding='utf-8').read())


def infer_type(col_name, col_type):
    base = TYPE_MAP.get(col_type)
    if base is None:
        return None
    if base == 'number':
        low = col_name.lower()
        for kw in DECIMAL_HINT:
            if kw in low:
                return 'decimal'
        return 'int'
    return base


def collect_enums(pages):
    """枚举来源：状态/级别类列的取值 + 页面筛选选项（去掉「全部」）"""
    out = {}
    for p in pages:
        filters = p.get('filters') or []
        fmap = {f[0]: [o for o in f[1] if o != '全部'] for f in filters}
        cols = p.get('columns') or []
        rows = p.get('rows') or []
        for ci, (name, _w, typ) in enumerate(cols):
            if typ not in ('status', 'level', 'sev'):
                continue
            vals = {str(r[ci]) for r in rows if ci < len(r) and str(r[ci]) not in ('', '—', 'None')}
            if len(vals) >= 2 or name in fmap:
                merged = sorted(vals | set(fmap.get(name, [])))
                if merged:
                    out.setdefault(name, set()).update(merged)
    return {k: sorted(v) for k, v in out.items()}


def build(pages, fmap):
    entities = {}
    page_conf = {}
    unmapped = {}
    enums = collect_enums(pages)

    for p in pages:
        pid = p['id']
        cols = p.get('columns') or []
        # 1) 页面配置：路由 / 表格列 / 筛选 / 表单
        page_conf[pid] = {
            'title': p.get('title'),
            'route': ROUTE.get(pid),
            'cardTitle': p.get('card_title'),
            'columns': [
                {'cn': name, 'en': fmap.get(name), 'type': typ, 'width': w,
                 'enumKey': name if typ in ('status', 'level', 'sev') else None}
                for name, w, typ in cols if typ not in ('op', 'check')
            ],
            'filters': [{'cn': f[0], 'options': [o for o in f[1] if o != '全部'], 'en': fmap.get(f[0])}
                        for f in (p.get('filters') or [])],
            'ops': p.get('ops'),
            'total': p.get('total'),
        }

        # 2) 实体：按 PAGE_ENTITY 映射，只取数据列
        if pid not in PAGE_ENTITY:
            continue
        ent, table, pk, skip = PAGE_ENTITY[pid]
        fields = []
        for name, _w, typ in cols:
            if typ in ('op', 'check') or name in skip:
                continue
            en = fmap.get(name)
            if en is None:
                unmapped.setdefault(pid, []).append(name)
            ftype = infer_type(name, typ)
            fields.append({
                'cn': name,
                'en': en,
                'type': ftype,
                'enum': enums.get(name) if ftype == 'enum' else None,
                'nullable': optional_field(name),
                'source': pid,
            })
        entities.setdefault(ent, {
            'entity': ent, 'table': table, 'pk': pk,
            'pages': [], 'fields': [],
        })
        entities[ent]['pages'].append(pid)
        # 同名实体（P06/P28 都指向 location）按字段名合并去重
        exist = {f['en'] or f['cn'] for f in entities[ent]['fields']}
        for f in fields:
            key = f['en'] or f['cn']
            if key not in exist:
                entities[ent]['fields'].append(f)
                exist.add(key)

    return {'entities': entities, 'pages': page_conf, 'enums': enums}, unmapped


def main():
    accept = '--accept' in sys.argv
    CUR.mkdir(parents=True, exist_ok=True)
    SNAP.mkdir(parents=True, exist_ok=True)

    fmap = load_field_map()
    data, unmapped = build(D.PAGES, fmap)

    meta = {
        'generatedAt': __import__('datetime').datetime.now().strftime('%Y-%m-%d %H:%M:%S'),
        'pageCount': len(D.PAGES),
        'entityCount': len(data['entities']),
        'source': 'prototype_data.py',
    }
    payload = {'meta': meta, **data}

    io.open(CUR / 'entities.json', 'w', encoding='utf-8').write(
        json.dumps({'meta': meta, 'entities': data['entities'], 'enums': data['enums']},
                   ensure_ascii=False, indent=2))
    io.open(CUR / 'pages.json', 'w', encoding='utf-8').write(
        json.dumps({'meta': meta, 'pages': data['pages']}, ensure_ascii=False, indent=2))
    io.open(CUR / 'unmapped.json', 'w', encoding='utf-8').write(
        json.dumps(unmapped, ensure_ascii=False, indent=2))

    print('导出完成：%d 页 / %d 实体' % (len(data['pages']), len(data['entities'])))
    if unmapped:
        print('待补映射 %d 列（见 契约/current/unmapped.json）' % sum(len(v) for v in unmapped.values()))

    if accept:
        for f in ('entities.json', 'pages.json'):
            io.open(SNAP / f, 'w', encoding='utf-8').write(
                io.open(CUR / f, encoding='utf-8').read())
        print('已将当前版本记为基线快照（契约/snapshot/）')


if __name__ == '__main__':
    main()
