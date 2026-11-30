import { forwardRef, type ButtonHTMLAttributes } from 'react';
import Button from '@mui/material/Button';

type Props = Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'color'>;
export const UiButton = forwardRef<HTMLButtonElement, Props>(function UiButton(
  { className = '', type = 'button', ...props },
  ref,
) {
  const text =
    className.includes('icon-button') ||
    className.includes('sidebar-backdrop') ||
    className.includes('navigation-') ||
    props['aria-current'] !== undefined;
  return (
    <Button
      {...props}
      ref={ref}
      type={type}
      className={className}
      disableRipple
      disableElevation
      variant={text ? 'text' : className.includes('secondary') ? 'outlined' : 'contained'}
    />
  );
});
