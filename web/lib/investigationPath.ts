import pack from "./investigation_path10.json";
import { createWorkPath, WorkPathPack } from "./inspectionPath";
export const investigationEngine = createWorkPath(
  pack as WorkPathPack,
  "investigation10",
);
