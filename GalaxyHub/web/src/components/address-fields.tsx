"use client";

import { INDIAN_STATES, isIndianMobile, isPincode } from "@/lib/validation";

export interface AddressValue {
  name: string;
  mobile: string;
  addressLine1: string;
  addressLine2: string;
  city: string;
  state: string;
  pincode: string;
}

export const EMPTY_ADDRESS: AddressValue = {
  name: "",
  mobile: "",
  addressLine1: "",
  addressLine2: "",
  city: "",
  state: "",
  pincode: "",
};

export type AddressErrors = Partial<Record<keyof AddressValue, string>>;

export function validateAddress(a: AddressValue): AddressErrors {
  const e: AddressErrors = {};
  if (a.name.trim().length < 2) e.name = "Enter the recipient's full name.";
  if (!isIndianMobile(a.mobile)) e.mobile = "Enter a 10-digit Indian mobile number.";
  if (a.addressLine1.trim().length < 3) e.addressLine1 = "Enter a house number and street.";
  if (a.city.trim().length < 2) e.city = "Enter a city.";
  if (!a.state.trim()) e.state = "Choose a state.";
  if (!isPincode(a.pincode)) e.pincode = "Enter a 6-digit PIN code.";
  return e;
}

export function AddressFields({
  value,
  onChange,
  errors = {},
  nameLabel = "Full name",
}: {
  value: AddressValue;
  onChange: (v: AddressValue) => void;
  errors?: AddressErrors;
  nameLabel?: string;
}) {
  const set = (k: keyof AddressValue) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    onChange({ ...value, [k]: e.target.value });

  const msg = (k: keyof AddressValue) =>
    errors[k] ? (
      <p id={`${k}-err`} className="mt-1.5 text-xs text-danger">
        {errors[k]}
      </p>
    ) : null;

  const common = (k: keyof AddressValue) => ({
    id: k,
    value: value[k],
    onChange: set(k),
    "aria-invalid": !!errors[k],
    "aria-describedby": errors[k] ? `${k}-err` : undefined,
  });

  return (
    <div className="grid grid-cols-1 gap-x-4 gap-y-4 sm:grid-cols-2">
      <div>
        <label className="field-label" htmlFor="name">{nameLabel}</label>
        <input className="field" autoComplete="name" {...common("name")} />
        {msg("name")}
      </div>
      <div>
        <label className="field-label" htmlFor="mobile">Mobile number</label>
        <input className="field" type="tel" inputMode="numeric" autoComplete="tel" placeholder="98765 43210" {...common("mobile")} />
        {msg("mobile")}
      </div>
      <div className="sm:col-span-2">
        <label className="field-label" htmlFor="addressLine1">Address</label>
        <input className="field" autoComplete="address-line1" placeholder="Flat / house no., building, street" {...common("addressLine1")} />
        {msg("addressLine1")}
      </div>
      <div className="sm:col-span-2">
        <label className="field-label" htmlFor="addressLine2">
          Area, landmark <span className="font-normal text-ink-faint">(optional)</span>
        </label>
        <input className="field" autoComplete="address-line2" {...common("addressLine2")} />
      </div>
      <div>
        <label className="field-label" htmlFor="city">City</label>
        <input className="field" autoComplete="address-level2" {...common("city")} />
        {msg("city")}
      </div>
      <div className="grid grid-cols-[1fr_8rem] gap-4">
        <div>
          <label className="field-label" htmlFor="state">State</label>
          <select className="field appearance-none" autoComplete="address-level1" {...common("state")}>
            <option value="">Select</option>
            {value.state && !INDIAN_STATES.includes(value.state) && <option value={value.state}>{value.state}</option>}
            {INDIAN_STATES.map((s) => (
              <option key={s} value={s}>
                {s}
              </option>
            ))}
          </select>
          {msg("state")}
        </div>
        <div>
          <label className="field-label" htmlFor="pincode">PIN code</label>
          <input className="field" inputMode="numeric" maxLength={6} autoComplete="postal-code" {...common("pincode")} />
          {msg("pincode")}
        </div>
      </div>
    </div>
  );
}
