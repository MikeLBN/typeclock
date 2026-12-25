"""The release signing key, made from the repository secret TYPECLOCK_SIGNING_SEED inside the build and never kept.

  signkey.py key OUT.pk8           writes the private key (PKCS#8) for apksigner, to a folder only the build reads
  signkey.py cert OUT.der          writes a new self-signed certificate for it (once, when the key is first set up)
  signkey.py check KEY.pk8 CERT    stops unless the certificate belongs to the key

The same secret always gives the same key: an ECDSA P-256 key whose private number comes from HKDF-SHA256 of the
secret. Whoever has the secret has the key, so the secret has to be long and random, and kept somewhere safe."""
import datetime, hashlib, os, sys
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.x509.oid import NameOID

P256_ORDER = 0xFFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551


def key():
    seed = os.environ.get("TYPECLOCK_SIGNING_SEED", "").strip().encode()
    if len(seed) < 24:
        sys.exit("TYPECLOCK_SIGNING_SEED is missing or shorter than 24 characters")
    okm = HKDF(algorithm=hashes.SHA256(), length=48, salt=b"typeclock", info=b"apk signing key 1").derive(seed)
    return ec.derive_private_key(int.from_bytes(okm, "big") % (P256_ORDER - 1) + 1, ec.SECP256R1())


def write(path, data):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(data)


what = sys.argv[1]
if what == "key":
    write(sys.argv[2], key().private_bytes(serialization.Encoding.DER, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
elif what == "cert":
    k = key()
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Typeclock"), x509.NameAttribute(NameOID.ORGANIZATION_NAME, "MikeLBN")])
    pub = k.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(k.public_key())
            .serial_number(int.from_bytes(hashlib.sha256(pub).digest()[:16], "big") >> 1)
            .not_valid_before(datetime.datetime(2026, 12, 25, tzinfo=datetime.timezone.utc))
            .not_valid_after(datetime.datetime(2126, 12, 25, tzinfo=datetime.timezone.utc))
            .sign(k, hashes.SHA256()))
    open(sys.argv[2], "wb").write(cert.public_bytes(serialization.Encoding.DER))
elif what == "check":
    k = serialization.load_der_private_key(open(sys.argv[2], "rb").read(), None)
    c = x509.load_der_x509_certificate(open(sys.argv[3], "rb").read())
    pub = lambda p: p.public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    if pub(k.public_key()) != pub(c.public_key()):
        sys.exit("The secret TYPECLOCK_SIGNING_SEED isn't the one this certificate was made with")
    print("key and certificate match")
else:
    sys.exit(__doc__)
