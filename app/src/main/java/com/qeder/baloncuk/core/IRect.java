package com.qeder.baloncuk.core;

/** Android'e bağımlı olmayan tamsayı dikdörtgen (birim testlerde de çalışsın diye). r ve b hariçtir. */
public final class IRect {
    public int l, t, r, b;

    public IRect(int l, int t, int r, int b) {
        this.l = l;
        this.t = t;
        this.r = r;
        this.b = b;
    }

    public IRect(IRect o) {
        this(o.l, o.t, o.r, o.b);
    }

    public int w() { return r - l; }

    public int h() { return b - t; }

    public int cx() { return (l + r) / 2; }

    public int cy() { return (t + b) / 2; }

    public boolean isEmpty() { return r <= l || b <= t; }

    public long area() { return isEmpty() ? 0 : (long) w() * h(); }

    public boolean contains(int x, int y) { return x >= l && x < r && y >= t && y < b; }

    public boolean contains(IRect o, int tol) {
        return o.l >= l - tol && o.t >= t - tol && o.r <= r + tol && o.b <= b + tol;
    }

    public boolean intersects(IRect o) {
        return o.l < r && o.r > l && o.t < b && o.b > t;
    }

    public IRect union(IRect o) {
        return new IRect(Math.min(l, o.l), Math.min(t, o.t), Math.max(r, o.r), Math.max(b, o.b));
    }

    /** Kesişim; kesişmiyorsa boş (isEmpty) dikdörtgen döner. */
    public IRect intersect(IRect o) {
        return new IRect(Math.max(l, o.l), Math.max(t, o.t), Math.min(r, o.r), Math.min(b, o.b));
    }

    public IRect expand(int dx, int dy) {
        return new IRect(l - dx, t - dy, r + dx, b + dy);
    }

    /** Merkeze doğru daraltır; aşırı daraltmada ortada 1 piksellik dikdörtgen bırakır. */
    public IRect inset(int dx, int dy) {
        int nl = l + dx, nr = r - dx, nt = t + dy, nb = b - dy;
        if (nr <= nl) { nl = cx(); nr = nl + 1; }
        if (nb <= nt) { nt = cy(); nb = nt + 1; }
        return new IRect(nl, nt, nr, nb);
    }

    public IRect clamp(int w, int h) {
        return new IRect(Math.max(0, l), Math.max(0, t), Math.min(w, r), Math.min(h, b));
    }

    public IRect offset(int dx, int dy) {
        return new IRect(l + dx, t + dy, r + dx, b + dy);
    }

    public IRect scale(double s) {
        return new IRect((int) Math.round(l * s), (int) Math.round(t * s),
                (int) Math.round(r * s), (int) Math.round(b * s));
    }

    /** İki dikdörtgenin kesişim alanının küçük olanın alanına oranı (0..1). */
    public double overlapOfSmaller(IRect o) {
        IRect x = intersect(o);
        long a = Math.min(area(), o.area());
        return a <= 0 ? 0 : (double) x.area() / a;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof IRect)) return false;
        IRect k = (IRect) o;
        return k.l == l && k.t == t && k.r == r && k.b == b;
    }

    @Override
    public int hashCode() {
        return ((l * 31 + t) * 31 + r) * 31 + b;
    }

    @Override
    public String toString() {
        return "[" + l + "," + t + "," + r + "," + b + "]";
    }
}
