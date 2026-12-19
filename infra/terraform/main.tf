terraform {
  required_version = ">= 1.6.0"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }
}

provider "aws" {
  region = var.aws_region
  default_tags {
    tags = {
      Project     = "RingWatch"
      Environment = var.environment
      ManagedBy   = "Terraform"
    }
  }
}

# 1. S3 Buckets: Raw Event Archive & Graph Snapshots with Lifecycle Rules (spec §8.8, §9, §18)
resource "aws_s3_bucket" "event_archive" {
  bucket_prefix = "ringwatch-event-archive-${var.environment}-"
  force_destroy = true
}

resource "aws_s3_bucket_lifecycle_configuration" "event_archive_lifecycle" {
  bucket = aws_s3_bucket.event_archive.id

  rule {
    id     = "transition-and-expire-raw-events"
    status = "Enabled"

    transition {
      days          = 30
      storage_class = "GLACIER"
    }

    expiration {
      days = 90
    }
  }
}

resource "aws_s3_bucket" "graph_snapshots" {
  bucket_prefix = "ringwatch-graph-snapshots-${var.environment}-"
  force_destroy = true
}

resource "aws_s3_bucket_lifecycle_configuration" "snapshots_lifecycle" {
  bucket = aws_s3_bucket.graph_snapshots.id

  rule {
    id     = "expire-old-snapshots"
    status = "Enabled"

    expiration {
      days = 14
    }
  }
}

# 2. Secrets Manager: HMAC Hashing Secret & JWT Signing Key (spec §12, §18)
resource "aws_secretsmanager_secret" "ringwatch_secrets" {
  name_prefix             = "ringwatch/${var.environment}/app-secrets-"
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "ringwatch_secrets_val" {
  secret_id = aws_secretsmanager_secret.ringwatch_secrets.id
  secret_string = jsonencode({
    RW_HASH_SECRET = var.rw_hash_secret
    RW_JWT_SECRET  = var.rw_jwt_secret
    DB_PASSWORD    = var.db_password
  })
}

# 3. RDS PostgreSQL 16 (Single-AZ db.t4g.micro for cost-conscious student demo, spec §18)
resource "aws_db_instance" "postgres" {
  identifier              = "ringwatch-${var.environment}-pg"
  engine                  = "postgres"
  engine_version          = "16"
  instance_class          = var.db_instance_class
  allocated_storage       = 20
  storage_encrypted       = true
  db_name                 = "rw_graph"
  username                = "ringwatch_admin"
  password                = var.db_password
  skip_final_snapshot     = true
  publicly_accessible     = false
  backup_retention_period = 1
}

# 4. ECS Fargate Cluster & CloudWatch Log Group (spec §18)
resource "aws_ecs_cluster" "ringwatch" {
  name = "ringwatch-${var.environment}-cluster"

  setting {
    name  = "containerInsights"
    value = "enabled"
  }
}

resource "aws_ecs_cluster_capacity_providers" "fargate_spot" {
  cluster_name       = aws_ecs_cluster.ringwatch.name
  capacity_providers = ["FARGATE_SPOT", "FARGATE"]

  default_capacity_provider_strategy {
    base              = 1
    weight            = 100
    capacity_provider = "FARGATE_SPOT"
  }
}

resource "aws_cloudwatch_log_group" "ringwatch_logs" {
  name              = "/ecs/ringwatch-${var.environment}"
  retention_in_days = 7
}

