import pack from "./handoff_path11.json";
import { createWorkPath, WorkPathPack } from "./inspectionPath";
export const handoffEngine = createWorkPath(pack as WorkPathPack, "handoff11");
