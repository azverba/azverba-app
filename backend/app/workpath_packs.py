"""Shared work-path pack registry: one place for every released path's pack and cloud key."""
import json
from pathlib import Path
_CONTENT=Path(__file__).parent/'content'
WORK_PATHS={
 'inspection-path':json.loads((_CONTENT/'inspection_path09.json').read_text()),
 'investigation-path':json.loads((_CONTENT/'investigation_path10.json').read_text()),
 'handoff-path':json.loads((_CONTENT/'handoff_path11.json').read_text()),
 'systems-path':json.loads((_CONTENT/'systems_path12.json').read_text()),
}
EYEBROWS={
 'inspection-path':'IQC → NCR → SUPPLIER → EMAIL',
 'investigation-path':'EVIDENCE → ACTION → REVIEW',
 'handoff-path':'OQC → REPORT → MEETING → HANDOFF',
 'systems-path':'AUDIT → RESPONSE → IMPROVEMENT → REVIEW',
}
