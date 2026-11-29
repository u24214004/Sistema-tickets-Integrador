import { useId, type ReactNode } from "react";
import Modal from "./Modal";

/**
 * Confirmation drawn by the app (not the browser's native window.confirm), so it matches the
 * rest of the interface and can hold extra fields. Focus starts on the close button, never on
 * the confirming one, so a stray Enter cannot confirm by accident.
 */
export default function ConfirmDialog({
  title,
  message,
  confirmLabel,
  cancelLabel = "Volver",
  pending = false,
  error,
  canConfirm = true,
  danger = false,
  onConfirm,
  onCancel,
  children,
}: {
  title: string;
  message: ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  pending?: boolean;
  error?: string;
  canConfirm?: boolean;
  /** Red confirm button, for actions that cannot be undone and discard work (cancel). */
  danger?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
  children?: ReactNode;
}) {
  const messageId = useId();
  const close = () => {
    if (!pending) onCancel();
  };
  return (
    <Modal
      title={title}
      onClose={close}
      className="confirm-dialog"
      role="alertdialog"
      describedBy={messageId}
    >
      <div className="confirm-body">
        <p id={messageId}>{message}</p>
        {children}
        {error ? (
          <div className="error" role="alert">
            {error}
          </div>
        ) : null}
        <div className="modal-actions">
          <button className="secondary" disabled={pending} onClick={close}>
            {cancelLabel}
          </button>
          <button
            className={danger ? "primary danger" : "primary"}
            disabled={pending || !canConfirm}
            onClick={onConfirm}
          >
            {pending ? "Enviando…" : confirmLabel}
          </button>
        </div>
      </div>
    </Modal>
  );
}
