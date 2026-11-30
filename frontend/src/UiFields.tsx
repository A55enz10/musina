import Checkbox from '@mui/material/Checkbox';
import FormControlLabel from '@mui/material/FormControlLabel';
import TextField from '@mui/material/TextField';
import type { ChangeEventHandler, ReactNode } from 'react';

export function UiSelect({
  id,
  label,
  value,
  onChange,
  disabled,
  required,
  children,
}: {
  id: string;
  label: string;
  value: string;
  onChange: ChangeEventHandler<HTMLInputElement | HTMLTextAreaElement>;
  disabled?: boolean;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <TextField
      select
      fullWidth
      id={id}
      label={label}
      value={value}
      onChange={onChange}
      disabled={disabled}
      slotProps={{ select: { native: true }, htmlInput: { required } }}
    >
      {children}
    </TextField>
  );
}
export function UiCheck({
  checked,
  onChange,
  children,
}: {
  checked: boolean;
  onChange: ChangeEventHandler<HTMLInputElement>;
  children: ReactNode;
}) {
  return (
    <FormControlLabel
      className="check"
      control={<Checkbox disableRipple checked={checked} onChange={onChange} />}
      label={children}
    />
  );
}
