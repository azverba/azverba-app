import { ReactNode } from "react";
export default function ToolWorkspace({
  kind,
  children,
}: {
  kind: string;
  children: ReactNode;
}) {
  return <div className={"az-tool az-tool-" + kind}>{children}</div>;
}
