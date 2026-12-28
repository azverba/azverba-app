"""Stable legacy cases plus additive linked writing practice."""
from .practice05 import CATALOG as LEGACY, check_unit
from .practice06 import CATALOG as STRAND
CATALOG=dict(version='work-writing-1',note=STRAND['note'],units=[*LEGACY['units'],*STRAND['units']])
BY_ID={u['id']:u for u in CATALOG['units']}
def check(unit_id,text,answers=None):
    result=check_unit(BY_ID[unit_id],text,answers)
    if unit_id.startswith('work-writing-'):result['note']=STRAND['note']
    return result

def versions(unit):
    return unit.get('content_version','0.5.0'),unit.get('rubric_version','0.5.0-features')
