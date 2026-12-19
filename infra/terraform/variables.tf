variable "aws_region" {
  description = "AWS region for RingWatch deployment"
  type        = string
  default     = "ap-south-1"
}

variable "environment" {
  description = "Deployment environment label"
  type        = string
  default     = "demo"
}

variable "db_instance_class" {
  description = "RDS instance type (cost-conscious default db.t4g.micro)"
  type        = string
  default     = "db.t4g.micro"
}

variable "db_password" {
  description = "Master password for RDS PostgreSQL"
  type        = string
  sensitive   = true
  default     = "ChangeMeInProd_RingWatch2026!"
}

variable "rw_hash_secret" {
  description = "HMAC-SHA256 secret for identifier hashing (>= 32 bytes)"
  type        = string
  sensitive   = true
  default     = "prod-ringwatch-hmac-secret-key-at-least-32-bytes-2026"
}

variable "rw_jwt_secret" {
  description = "HS256 secret for analyst JWT tokens (>= 32 bytes)"
  type        = string
  sensitive   = true
  default     = "prod-ringwatch-jwt-signing-secret-at-least-32-bytes-2026"
}

